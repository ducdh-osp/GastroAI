package vn.gastroai.be.application.chat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import vn.gastroai.be.application.rag.RagSource;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.gastroai.be.infrastructure.filestorage.ChatAttachmentStorage;
import vn.gastroai.be.application.support.OwnedResourceLoader;
import vn.gastroai.be.application.support.ResourceNotFoundException;
import vn.gastroai.be.application.rag.RagAnswer;
import vn.gastroai.be.domain.auth.Patient;
import vn.gastroai.be.domain.chat.ChatAttachment;
import vn.gastroai.be.domain.chat.ChatMessage;
import vn.gastroai.be.domain.chat.ChatSession;
import vn.gastroai.be.domain.chat.MessageRating;
import vn.gastroai.be.infrastructure.persistence.postgres.ChatAttachmentRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.ChatMessageRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.ChatSessionRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.MessageRatingRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.PatientRepository;

import java.util.List;

/**
 * Quản lý lịch sử phiên chat và đánh giá phản hồi AI.
 * <p>
 * Luồng cơ bản:
 * <ol>
 * <li>FE gửi câu hỏi → ChatController gọi ChatService.ask() như cũ.</li>
 * <li>ChatController gọi thêm ChatHistoryService.saveExchange() để lưu cả tin
 * nhắn
 * patient lẫn câu trả lời assistant vào DB.</li>
 * <li>FE hiển thị nút 👍/👎 dưới câu trả lời → gọi POST
 * /api/v1/chat/messages/{id}/rating.</li>
 * <li>ChatController gọi ChatHistoryService.rateMessage() để UPSERT đánh
 * giá.</li>
 * </ol>
 */
@Service
public class ChatHistoryService {

    private final ChatSessionRepository sessionRepository;
    private final ChatMessageRepository messageRepository;
    private final MessageRatingRepository ratingRepository;
    private final PatientRepository patientRepository;
    private final ChatAttachmentRepository attachmentRepository;
    private final ObjectMapper objectMapper;
    private final ChatAttachmentStorage attachmentStorage;

    public ChatHistoryService(ChatSessionRepository sessionRepository,
            ChatMessageRepository messageRepository,
            MessageRatingRepository ratingRepository,
            PatientRepository patientRepository,
            ChatAttachmentRepository attachmentRepository,
            ObjectMapper objectMapper, ChatAttachmentStorage attachmentStorage) {
        this.sessionRepository = sessionRepository;
        this.messageRepository = messageRepository;
        this.ratingRepository = ratingRepository;
        this.patientRepository = patientRepository;
        this.attachmentRepository = attachmentRepository;
        this.objectMapper = objectMapper;
        this.attachmentStorage = attachmentStorage;
    }

    @Transactional("postgresTransactionManager")
    public Long createSession(Long patientId, String clientId, String question) {
        String title = question.length() > 60 ? question.substring(0, 60) + "…" : question;
        sessionRepository.createOnce(patientId, title, clientId);
        return sessionRepository.findByPatientIdAndClientConversationId(patientId, clientId).orElseThrow().getId();
    }

    /** Persist the question and reserve its answer before any external AI calls. */
    @Transactional("postgresTransactionManager")
    public StartedExchange startExchange(Long patientId, Long sessionId, String requestId, String question,
            List<ChatAttachmentProcessor.AttachmentResult> attachments) {
        ChatSession session;
        if (sessionId == null) {
            Patient patient = patientRepository.findById(patientId).orElseThrow();
            session = sessionRepository.save(new ChatSession(patient,
                    question.length() > 60 ? question.substring(0, 60) + "…" : question));
        } else {
            session = OwnedResourceLoader.loadOwned(sessionRepository.findForUpdate(sessionId),
                    s -> s.getPatient().getId().equals(patientId), "Không tìm thấy phiên chat");
        }
        ChatMessage previous = requestId == null ? null : messageRepository
                .findBySessionIdAndClientRequestIdAndSender(session.getId(), requestId, "assistant").orElse(null);
        if (previous != null) {
            ChatMessage patient = messageRepository.findBySessionIdAndClientRequestIdAndSender(
                    session.getId(), requestId, "patient").orElseThrow();
            if (!patient.getContent().equals(question)) throw new IllegalArgumentException("Mã tin nhắn đã được sử dụng");
            if ("failed".equals(previous.getGenerationStatus())) previous.setGenerationStatus("replying");
            return new StartedExchange(new SavedExchange(session.getId(), patient.getId(), previous.getId()),
                    previous.getGenerationStatus(), previous.getContent(), false,
                    fromJson(previous.getSources(), new TypeReference<List<RagSource>>() {}),
                    fromJson(previous.getRelatedQuestions(), new TypeReference<List<String>>() {}),
                    previous.isEmergency(), fromJson(previous.getMatchedGroups(), new TypeReference<List<String>>() {}));
        }
        ChatMessage patient = new ChatMessage(session, "patient", question, null, null, false, null);
        patient.setClientRequestId(requestId);
        messageRepository.save(patient);
        ChatMessage assistant = new ChatMessage(session, "assistant", "", null, null, false, null);
        assistant.setClientRequestId(requestId);
        assistant.setGenerationStatus("replying");
        messageRepository.save(assistant);
        for (var attachment : attachments) {
            attachmentRepository.save(new ChatAttachment(patient, attachment.storedName(),
                    attachment.originalFilename(), attachment.contentType(), attachment.sizeBytes()));
        }
        session.setUpdatedAt(assistant.getCreatedAt());
        return new StartedExchange(new SavedExchange(session.getId(), patient.getId(), assistant.getId()),
                "replying", "", true, List.of(), List.of(), false, List.of());
    }

    @Transactional("postgresTransactionManager")
    public void finishExchange(Long assistantId, RagAnswer answer, String status, boolean emergency, List<String> groups) {
        ChatMessage assistant = messageRepository.findById(assistantId).orElseThrow();
        if (!"replying".equals(assistant.getGenerationStatus())) return;
        assistant.setContent(answer.answer());
        assistant.setSources(toJson(answer.sources()));
        assistant.setRelatedQuestions(toJson(answer.relatedQuestions()));
        assistant.setEmergency(emergency);
        assistant.setMatchedGroups(toJson(groups));
        assistant.setGenerationStatus(status);
        assistant.getSession().setUpdatedAt(java.time.Instant.now());
    }

    private <T> List<T> fromJson(String json, TypeReference<List<T>> type) {
        if (json == null) return List.of();
        try { return objectMapper.readValue(json, type); }
        catch (JsonProcessingException exception) { return List.of(); }
    }

    public record StartedExchange(SavedExchange ids, String status, String content, boolean created,
            List<RagSource> sources, List<String> relatedQuestions,
            boolean emergency, List<String> matchedGroups) {}

    // ─────────────────────────────── Session ────────────────────────────────

    /**
     * Lưu cả cặp (câu hỏi patient + câu trả lời assistant) vào phiên chat.
     * Nếu sessionId == null → tạo phiên mới, đặt title = 60 ký tự đầu của câu hỏi.
     * Trả về SavedExchange chứa sessionId và messageId của câu trả lời assistant
     * (FE cần messageId để gọi rating sau).
     */
    @Transactional("postgresTransactionManager")
    public SavedExchange saveExchange(Long patientId, Long sessionId,
            String question, RagAnswer ragAnswer, boolean emergency,
            List<String> matchedGroups) {
        Patient patient = patientRepository.findById(patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Khong tim thay benh nhan"));

        // Lấy hoặc tạo phiên
        ChatSession session;
        if (sessionId != null) {
            session = OwnedResourceLoader.loadOwned(sessionRepository.findForUpdate(sessionId),
                    s -> s.getPatient().getId().equals(patientId),
                    "Khong tim thay phien chat hoac ban khong co quyen truy cap");
        } else {
            String title = question.length() > 60 ? question.substring(0, 60) + "…" : question;
            session = sessionRepository.save(new ChatSession(patient, title));
        }

        // Lưu tin nhắn của patient
        ChatMessage patientMsg = messageRepository.save(
                new ChatMessage(session, "patient", question, null, null, false, null));

        // Serialize sources + relatedQuestions
        String sourcesJson = toJson(ragAnswer.sources());
        String questionsJson = toJson(ragAnswer.relatedQuestions());
        String matchedGroupsJson = toJson(matchedGroups);

        // Lưu câu trả lời assistant
        ChatMessage assistantMsg = messageRepository.save(
                new ChatMessage(session, "assistant", ragAnswer.answer(),
                        sourcesJson, questionsJson, emergency, matchedGroupsJson));

        // Cập nhật updatedAt của session để sort đúng "mới nhất trước"
        session.setUpdatedAt(assistantMsg.getCreatedAt());
        sessionRepository.save(session);

        return new SavedExchange(session.getId(), patientMsg.getId(), assistantMsg.getId());
    }

    /** Link files for the non-streaming endpoints. Streaming saves them in startExchange's transaction. */
    @Transactional("postgresTransactionManager")
    public void saveAttachments(Long patientMessageId, List<ChatAttachmentProcessor.AttachmentResult> attachments) {
        if (attachments.isEmpty())
            return;
        ChatMessage message = messageRepository.findById(patientMessageId)
                .orElseThrow(() -> new ResourceNotFoundException("Khong tim thay tin nhan"));
        // Serialize attachment linking with deletion so a concurrent upload cannot
        // add a file after deleteSession has collected its cleanup list.
        sessionRepository.findForUpdate(message.getSession().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Khong tim thay phien chat"));
        for (ChatAttachmentProcessor.AttachmentResult attachment : attachments) {
            attachmentRepository.save(new ChatAttachment(message, attachment.storedName(),
                    attachment.originalFilename(), attachment.contentType(), attachment.sizeBytes()));
        }
    }

    /** Danh sách phiên chat phân trang, mới nhất trước, của 1 bệnh nhân. */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public Page<ChatSession> listSessions(Long patientId, int page, int size) {
        return listSessions(patientId, null, page, size);
    }

    /** Danh sách phiên chat của 1 bệnh nhân, hỗ trợ tìm theo tiêu đề hoặc toàn bộ nội dung hỏi/đáp. */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public Page<ChatSession> listSessions(Long patientId, String query, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "updatedAt"));
        if (query == null || query.isBlank()) {
            return sessionRepository.findByPatientId(patientId, pageable);
        }
        String escaped = query.trim()
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return sessionRepository.searchByPatientAndContent(patientId, escaped, pageable);
    }

    /** Toàn bộ tin nhắn trong 1 phiên (kiểm tra quyền sở hữu). */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public List<ChatMessage> listMessages(Long patientId, Long sessionId) {
        ChatSession session = getOwnedSession(patientId, sessionId);
        return listMessagesForSession(session);
    }

    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public List<ChatMessage> listMessagesForSession(ChatSession session) {
        return messageRepository.findBySessionIdOrderByCreatedAtAsc(session.getId());
    }

    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public ChatSession getOwnedSession(Long patientId, Long sessionId) {
        return OwnedResourceLoader.loadOwned(sessionRepository.findById(sessionId),
                s -> s.getPatient().getId().equals(patientId),
                "Khong tim thay phien chat hoac ban khong co quyen truy cap");
    }

    /**
     * Đính kèm của nhiều tin nhắn 1 lượt - dùng cùng listMessages() để tránh N+1
     * (giống rating).
     */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public List<ChatAttachment> listAttachments(List<Long> messageIds) {
        return attachmentRepository.findByMessageIdIn(messageIds);
    }

    /**
     * Lấy 1 file đính kèm cụ thể để trả về nội dung (download/hiển thị lại trong
     * lịch sử) -
     * kiểm tra attachment đó thực sự thuộc 1 message trong đúng phiên chat của bệnh
     * nhân này,
     * không chỉ tin vào attachmentId do client gửi lên.
     */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public ChatAttachment getOwnedAttachment(Long patientId, Long sessionId, Long attachmentId) {
        ChatSession session = OwnedResourceLoader.loadOwned(sessionRepository.findById(sessionId),
                s -> s.getPatient().getId().equals(patientId),
                "Khong tim thay phien chat hoac ban khong co quyen truy cap");
        ChatAttachment attachment = attachmentRepository.findById(attachmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Khong tim thay file dinh kem"));
        if (!attachment.getMessage().getSession().getId().equals(session.getId())) {
            throw new ResourceNotFoundException("Khong tim thay file dinh kem");
        }
        return attachment;
    }

    /** Xóa phiên thuộc bệnh nhân cùng toàn bộ tin nhắn và đánh giá liên quan. */
    @Transactional("postgresTransactionManager")
    public void deleteSession(Long patientId, Long sessionId) {
        ChatSession session = OwnedResourceLoader.loadOwned(sessionRepository.findForUpdate(sessionId),
                s -> s.getPatient().getId().equals(patientId),
                "Khong tim thay phien chat hoac ban khong co quyen truy cap");
        // Các FK chat_messages/session_id và message_ratings/message_id có ON DELETE
        // CASCADE.
        List<String> storedNames = attachmentRepository.findByMessageSessionId(sessionId).stream()
                .map(ChatAttachment::getStoredName).toList();
        sessionRepository.delete(session);
        // A rollback must preserve files along with their database records.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                storedNames.forEach(attachmentStorage::delete);
            }
        });
    }

    // ─────────────────────────────── Rating ─────────────────────────────────

    /**
     * UPSERT đánh giá (HELPFUL / UNHELPFUL) của bệnh nhân cho 1 câu trả lời
     * assistant.
     * Kiểm tra: message phải thuộc phiên của đúng bệnh nhân + sender phải là
     * 'assistant'.
     */
    @Transactional("postgresTransactionManager")
    public void rateMessage(Long patientId, Long messageId, String rating) {
        ChatMessage message = messageRepository.findById(messageId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin nhắn"));

        if (!message.getSession().getPatient().getId().equals(patientId)) {
            throw new ResourceNotFoundException("Không tìm thấy tin nhắn hoặc bạn không có quyền truy cập");
        }
        if (!"sent".equals(message.getGenerationStatus())) {
            throw new IllegalArgumentException("Chỉ đánh giá câu trả lời đã hoàn tất");
        }
        if (!"assistant".equals(message.getSender())) {
            throw new IllegalArgumentException("Chỉ được đánh giá câu trả lời của AI");
        }
        if (!"HELPFUL".equals(rating) && !"UNHELPFUL".equals(rating)) {
            throw new IllegalArgumentException("Rating phải là HELPFUL hoặc UNHELPFUL");
        }

        // UPSERT: tìm rating cũ nếu có, cập nhật; nếu không có thì tạo mới
        MessageRating mr = ratingRepository.findByMessageId(messageId)
                .orElseGet(() -> new MessageRating(message, rating));
        mr.setRating(rating);
        mr.setRatedAt(java.time.Instant.now());
        ratingRepository.save(mr);
    }

    // ─────────────────────────────── Helpers ────────────────────────────────

    private String toJson(Object value) {
        if (value == null)
            return null;
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    /** Kết quả trả về sau khi lưu một lượt trao đổi chat. */
    public record SavedExchange(Long sessionId, Long patientMessageId, Long assistantMessageId) {
    }
}
