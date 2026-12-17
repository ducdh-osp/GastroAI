package vn.gastroai.be.api.chat;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.gastroai.be.api.support.AuthenticatedRequest;
import vn.gastroai.be.application.chat.ChatAnswer;
import vn.gastroai.be.application.chat.ChatAttachmentProcessor;
import vn.gastroai.be.application.chat.ChatHistoryService;
import vn.gastroai.be.application.chat.ChatService;
import vn.gastroai.be.application.rag.RagAnswer;
import vn.gastroai.be.application.rag.StreamingDoneEvent;
import vn.gastroai.be.application.rag.StreamingRagQueryService;
import vn.gastroai.be.application.triage.TriageAlertService;
import vn.gastroai.be.infrastructure.ai.ImagePart;

import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import vn.gastroai.be.application.chat.GenerationCancellation;
import vn.gastroai.be.domain.triage.TriageResult;
import java.util.Objects;


@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    /**
     * Thời gian tối đa của một luồng SSE. Trước đây 120 giây: khi Gemini chậm hoặc phải thử lại
     * vì hết hạn mức, câu trả lời chưa xong đã bị cắt, FE báo mất kết nối dù BE vẫn lưu được.
     */
    static final long STREAM_TIMEOUT_MS = 300_000L;

    private final ChatService chatService;
    private final ChatHistoryService chatHistoryService;
    private final StreamingRagQueryService streamingRagQueryService;
    private final TriageAlertService triageAlertService;
    private final ChatAttachmentProcessor attachmentProcessor;
    // Không phải bean riêng: controller là singleton nên một registry dùng chung cả ứng dụng.
    private final ChatStreamRegistry streamRegistry = new ChatStreamRegistry();

    public ChatController(
            ChatService chatService,
            ChatHistoryService chatHistoryService,
            StreamingRagQueryService streamingRagQueryService,
            TriageAlertService triageAlertService,
            ChatAttachmentProcessor attachmentProcessor) {

        this.chatService = chatService;
        this.chatHistoryService = chatHistoryService;
        this.streamingRagQueryService = streamingRagQueryService;
        this.triageAlertService = triageAlertService;
        this.attachmentProcessor = attachmentProcessor;
    }

    /**
     * Gửi câu hỏi, nhận câu trả lời AI,
     * đồng thời lưu câu hỏi và câu trả lời vào lịch sử chat.
     */
    @PostMapping("/messages")
    public ChatMessageResponse sendMessage(
            @Valid @RequestBody ChatMessageRequest request,
            Principal principal,
            Authentication authentication) {

        Long patientId = AuthenticatedRequest.patientId(principal, authentication);
        validateSessionOwnership(patientId, request.sessionId());

        Long[] alertIdHolder = new Long[1];

        ChatAnswer chatAnswer = chatService.ask(request.content(), patientId, List.of(), null, triageResult -> {
            if (triageResult.emergency()) {
                try {
                    alertIdHolder[0] = triageAlertService.createAndPublish(
                            patientId,
                            null,
                            request.content(),
                            triageResult.matchedGroups());
                } catch (Exception exception) {
                    log.error("Khong the tao/gui canh bao Triage cho patientId={}: {}",
                            patientId, exception.getMessage(), exception);
                }
            }
        });

        RagAnswer ragAnswer = chatAnswer.ragAnswer();

        List<ChatSourceResponse> sources = ragAnswer.sources()
                .stream()
                .map(source -> new ChatSourceResponse(
                        source.documentTitle(),
                        source.snippet(),
                        source.sourceUrl()))
                .toList();

        ChatHistoryService.SavedExchange saved = chatHistoryService.saveExchange(
                patientId,
                request.sessionId(),
                request.content(),
                ragAnswer,
                chatAnswer.emergency(),
                chatAnswer.matchedGroups());

        if (alertIdHolder[0] != null) {
            try {
                triageAlertService.linkConversation(
                        alertIdHolder[0], saved.assistantMessageId());
            } catch (Exception exception) {
                log.error("Khong the gan messageId vao canh bao Triage id={}: {}",
                        alertIdHolder[0], exception.getMessage(), exception);
            }
        }

        return ChatMessageResponse.assistantReply(
                ragAnswer.answer(),
                sources,
                ragAnswer.relatedQuestions(),
                chatAnswer.emergency(),
                chatAnswer.matchedGroups(),
                saved.assistantMessageId(),
                saved.sessionId());
    }

    /**
     * Nhu sendMessage(), nhung nhan them file/anh dinh kem (UC chat dinh kem) - endpoint rieng
     * (khong doi sendMessage() hien co) de khong phai sua lai toan bo test/contract JSON dang
     * dung cho truong hop khong co dinh kem (van la da so request). files rong hoac thieu van
     * hoat dong binh thuong, giong het sendMessage().
     *
     * Day la duong khong streaming - ca cau tra loi tra ve 1 lan. Muon stream va co dinh kem
     * thi goi /messages/stream-with-attachments.
     */
    @PostMapping(value = "/messages/with-attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ChatMessageResponse sendMessageWithAttachments(
            @Valid @RequestPart("request") ChatMessageRequest request,
            @RequestPart(value = "files", required = false) List<MultipartFile> files,
            Principal principal,
            Authentication authentication) {

        Long patientId = AuthenticatedRequest.patientId(principal, authentication);
        validateSessionOwnership(patientId, request.sessionId());
        List<MultipartFile> attachedFiles = files == null ? List.of() : files.stream().filter(Objects::nonNull).toList();
        ChatAttachmentProcessor.ProcessedAttachments processed = attachmentProcessor.process(attachedFiles);

        boolean attachmentsLinked = processed.attachments().isEmpty();
        try {
            Long[] alertIdHolder = new Long[1];

            ChatAnswer chatAnswer = chatService.ask(request.content(), patientId, processed.images(), processed.documentText(),
                    triageResult -> {
                        if (triageResult.emergency()) {
                            try {
                                alertIdHolder[0] = triageAlertService.createAndPublish(
                                        patientId,
                                        null,
                                        request.content(),
                                        triageResult.matchedGroups());
                            } catch (Exception exception) {
                                log.error("Khong the tao/gui canh bao Triage cho patientId={}: {}",
                                        patientId, exception.getMessage(), exception);
                            }
                        }
                    });

            RagAnswer ragAnswer = chatAnswer.ragAnswer();

            List<ChatSourceResponse> sources = ragAnswer.sources()
                    .stream()
                    .map(source -> new ChatSourceResponse(
                            source.documentTitle(),
                            source.snippet(),
                            source.sourceUrl()))
                    .toList();

            ChatHistoryService.SavedExchange saved = chatHistoryService.saveExchange(
                    patientId,
                    request.sessionId(),
                    request.content(),
                    ragAnswer,
                    chatAnswer.emergency(),
                    chatAnswer.matchedGroups());

            chatHistoryService.saveAttachments(saved.patientMessageId(), processed.attachments());
            attachmentsLinked = true;

            if (alertIdHolder[0] != null) {
                try {
                    triageAlertService.linkConversation(
                            alertIdHolder[0], saved.assistantMessageId());
                } catch (Exception exception) {
                    log.error("Khong the gan messageId vao canh bao Triage id={}: {}",
                            alertIdHolder[0], exception.getMessage(), exception);
                }
            }

            return ChatMessageResponse.assistantReply(
                    ragAnswer.answer(),
                    sources,
                    ragAnswer.relatedQuestions(),
                    chatAnswer.emergency(),
                    chatAnswer.matchedGroups(),
                    saved.assistantMessageId(),
                    saved.sessionId());
        } finally {
            if (!attachmentsLinked) {
                attachmentProcessor.discard(processed.attachments());
            }
        }
    }

    /**
     * Đánh giá câu trả lời AI.
     */
    @PostMapping("/messages/{messageId}/rating")
    public void rateMessage(
            @PathVariable Long messageId,
            @Valid @RequestBody RateMessageRequest request,
            Principal principal,
            Authentication authentication) {

        Long patientId = AuthenticatedRequest.patientId(principal, authentication);

        chatHistoryService.rateMessage(
                patientId,
                messageId,
                request.rating());
    }

    /**
     * Streaming câu trả lời từ Gemini thông qua SSE. Tin nhắn KHÔNG có file đính kèm - có
     * đính kèm thì gọi /messages/stream-with-attachments.
     */
    // Khong khai bao produces = text/event-stream: SseEmitter tu dat Content-Type khi stream.
    // Neu khai bao, loi validation (400) khong ghi duoc body JSON -> FE nhan body rong (BUG-06).
    @PostMapping(value = "/messages/stream")
    public SseEmitter streamMessage(
            @Valid @RequestBody ChatMessageRequest request,
            Principal principal,
            Authentication authentication,
            HttpServletResponse response) {

        Long patientId = AuthenticatedRequest.patientId(principal, authentication);
        validateSessionOwnership(patientId, request.sessionId());

        return startStreaming(request, patientId, response, List.of(), null, List.of());
    }

    /**
     * Nhu streamMessage(), nhung nhan them file/anh dinh kem va stream cau tra loi qua SSE -
     * gop ca 2 dac diem cua sendMessageWithAttachments() (nhan multipart) va streamMessage()
     * (tra loi dan qua SSE).
     *
     * QUAN TRONG: attachmentProcessor.process(files) PHAI duoc goi NGAY TAI DAY, trong thread
     * cua controller, TRUOC KHI return SseEmitter. Spring se xoa file tam cua multipart request
     * ngay khi method controller return, du luong sinh cau tra loi van con chay tiep tren
     * virtual thread sau do - doc file dinh kem trong virtual thread luc nay co the gap file
     * da bi xoa mat.
     */
    @PostMapping(value = "/messages/stream-with-attachments",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SseEmitter streamMessageWithAttachments(
            @Valid @RequestPart("request") ChatMessageRequest request,
            @RequestPart(value = "files", required = false) List<MultipartFile> files,
            Principal principal,
            Authentication authentication,
            HttpServletResponse response) {

        Long patientId = AuthenticatedRequest.patientId(principal, authentication);
        validateSessionOwnership(patientId, request.sessionId());

        List<MultipartFile> attachedFiles = files == null ? List.of() : files.stream().filter(Objects::nonNull).toList();
        ChatAttachmentProcessor.ProcessedAttachments processed = attachmentProcessor.process(attachedFiles);

        return startStreaming(request, patientId, response, processed.images(), processed.documentText(), processed.attachments());
    }

    private void validateSessionOwnership(Long patientId, Long sessionId) {
        if (sessionId != null) {
            chatHistoryService.getOwnedSession(patientId, sessionId);
        }
    }

    public record CreateSessionRequest(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 64) String clientConversationId,
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 1000) String content) {}
    public record SessionCreated(Long sessionId) {}
    public record CancelRequest(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 64) String clientRequestId) {}

    @PostMapping("/sessions")
    public SessionCreated createSession(@Valid @RequestBody CreateSessionRequest request,
            Principal principal, Authentication authentication) {
        return new SessionCreated(chatHistoryService.createSession(
                AuthenticatedRequest.patientId(principal, authentication), request.clientConversationId(), request.content()));
    }

    @PostMapping("/messages/cancel")
    public void cancel(@Valid @RequestBody CancelRequest request, Principal principal, Authentication authentication) {
        streamRegistry.cancel(new ChatStreamRegistry.Key(
                AuthenticatedRequest.patientId(principal, authentication), request.clientRequestId()));
    }

    private SseEmitter startStreaming(ChatMessageRequest request, Long patientId, HttpServletResponse response,
            List<ImagePart> images, String documentText,
            List<ChatAttachmentProcessor.AttachmentResult> attachments) {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache");
        String requestId = request.clientRequestId() == null || request.clientRequestId().isBlank()
                ? java.util.UUID.randomUUID().toString() : request.clientRequestId();
        ChatStreamRegistry.Key key = new ChatStreamRegistry.Key(patientId, requestId);
        ChatStreamRegistry.Entry prior;
        try {
            if (request.supersedesRequestId() != null && !requestId.equals(request.supersedesRequestId())) {
                streamRegistry.cancel(new ChatStreamRegistry.Key(patientId, request.supersedesRequestId()));
            }
            prior = streamRegistry.startOrJoin(key, Instant.now(), request.clientConversationId(), request.sequence(), request.sessionId());
        } catch (RuntimeException exception) {
            attachmentProcessor.discard(attachments);
            throw exception;
        }
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        if (prior != null) {
            attachmentProcessor.discard(attachments);
            streamRegistry.join(prior, emitter);
            return emitter;
        }
        streamRegistry.markRunning(key);
        ChatStreamRegistry.Entry entry = streamRegistry.get(key);
        AtomicBoolean clientGone = new AtomicBoolean(false);
        emitter.onError(exception -> clientGone.set(true));
        emitter.onTimeout(() -> clientGone.set(true));
        // A network disconnect is not an intentional cancellation: retries still join this work.
        Thread.startVirtualThread(() -> {
            ChatHistoryService.StartedExchange started = null;
            StreamingRagQueryService.StreamingResult result = null;
            StringBuilder partial = new StringBuilder();
            TriageResult[] triage = {TriageResult.safe()};
            Long[] alertId = {null};
            boolean attachmentsLinked = attachments.isEmpty();
            Exception failure = null;
            try {
                // Save the submitted question even if cancellation arrived just before this worker started.
                started = chatHistoryService.startExchange(patientId, request.sessionId(), requestId,
                        request.content(), attachments);
                if (!started.created() && !attachments.isEmpty()) attachmentProcessor.discard(attachments);
                attachmentsLinked = true;
                sendEvent(emitter, clientGone, "accepted", started.ids());
                if ("sent".equals(started.status()) || "stopped".equals(started.status())) {
                    var done = new StreamingDoneEvent(started.sources(), started.relatedQuestions(), started.emergency(),
                            started.matchedGroups(), started.ids().sessionId(), started.ids().assistantMessageId(), started.status());
                    streamRegistry.complete(key, started.content(), done);
                    if (!started.content().isEmpty()) sendEvent(emitter, clientGone, null, started.content());
                    sendEvent(emitter, clientGone, "done", done);
                    completeEmitter(emitter);
                    return;
                }
                entry.cancellation.bind();
                result = streamingRagQueryService.streamAnswer(request.content(), images, documentText, patientId,
                        token -> {
                            entry.cancellation.check();
                            partial.append(token);
                            sendEvent(emitter, clientGone, null, token);
                        }, checked -> {
                            triage[0] = checked;
                            if (checked.emergency()) {
                                try {
                                    alertId[0] = triageAlertService.createAndPublish(patientId, null,
                                            request.content(), checked.matchedGroups());
                                } catch (Exception exception) {
                                    log.error("Không thể tạo cảnh báo Triage cho patientId={}", patientId, exception);
                                }
                            }
                        });
            } catch (Exception exception) {
                failure = exception;
            } finally {
                entry.cancellation.close();
                if (!attachmentsLinked) attachmentProcessor.discard(attachments);
            }
            String status = streamRegistry.finishStatus(key, failure != null);
            try {
                if (started == null) throw new IllegalStateException("Không thể lưu câu hỏi", failure);
                RagAnswer answer = "sent".equals(status)
                        ? new RagAnswer(result.answer(), result.sources(), result.relatedQuestions())
                        : new RagAnswer(partial.toString(), List.of(), List.of());
                boolean emergency = result != null ? result.emergency() : triage[0].emergency();
                List<String> groups = result != null ? result.matchedGroups() : triage[0].matchedGroups();
                chatHistoryService.finishExchange(started.ids().assistantMessageId(), answer, status, emergency, groups);
                if (alertId[0] != null) {
                    try { triageAlertService.linkConversation(alertId[0], started.ids().assistantMessageId()); }
                    catch (Exception exception) { log.error("Không thể liên kết cảnh báo Triage", exception); }
                }
                if ("failed".equals(status)) throw new IllegalStateException("AI generation failed", failure);
                var done = new StreamingDoneEvent(answer.sources(), answer.relatedQuestions(), emergency, groups,
                        started.ids().sessionId(), started.ids().assistantMessageId(), status);
                streamRegistry.complete(key, answer.answer(), done);
                sendEvent(emitter, clientGone, "done", done);
            } catch (Exception exception) {
                log.error("Lỗi stream chat cho patientId={}", patientId, exception);
                streamRegistry.fail(key);
                sendEvent(emitter, clientGone, "error", "Khong the nhan duoc cau tra loi tu AI. Vui long thu lai.");
            }
            completeEmitter(emitter);
        });
        return emitter;
    }

    private static void sendEvent(SseEmitter emitter, AtomicBoolean clientGone, String name, Object data) {
        if (clientGone.get()) return;
        try {
            var event = SseEmitter.event().data(data);
            if (name != null) event.name(name);
            emitter.send(event);
        } catch (Exception exception) { clientGone.set(true); }
    }

    private static void completeEmitter(SseEmitter emitter) {
        try { emitter.complete(); } catch (Exception ignored) { }
    }
}
