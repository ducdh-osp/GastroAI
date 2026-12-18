package vn.gastroai.be.application.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.gastroai.be.application.rag.RagAnswer;
import vn.gastroai.be.domain.auth.Patient;
import vn.gastroai.be.domain.chat.ChatMessage;
import vn.gastroai.be.domain.chat.ChatSession;
import vn.gastroai.be.infrastructure.persistence.postgres.*;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChatHistoryStreamingTest {
    private final ChatSessionRepository sessions = mock(ChatSessionRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final ChatAttachmentRepository attachments = mock(ChatAttachmentRepository.class);
    private final ChatHistoryService history = new ChatHistoryService(sessions, messages,
            mock(MessageRatingRepository.class), mock(PatientRepository.class), attachments, new ObjectMapper(),
            mock(vn.gastroai.be.infrastructure.filestorage.ChatAttachmentStorage.class));
    private ChatSession session;

    @BeforeEach void setup() {
        Patient patient = new Patient();
        patient.setId(1L);
        session = new ChatSession(patient, "question");
        session.setId(7L);
        when(sessions.findForUpdate(7L)).thenReturn(Optional.of(session));
        AtomicLong next = new AtomicLong(10);
        when(messages.save(any())).thenAnswer(call -> {
            ChatMessage message = call.getArgument(0);
            message.setId(next.getAndIncrement());
            return message;
        });
    }

    @Test void savesQuestionAndAttachmentsBeforeAnswerExists() {
        var files = List.of(new ChatAttachmentProcessor.AttachmentResult("stored.pdf", "doc.pdf", "application/pdf", 5));
        var started = history.startExchange(1L, 7L, "A", "question", files);
        assertEquals("replying", started.status());
        assertEquals(10L, started.ids().patientMessageId());
        assertEquals(11L, started.ids().assistantMessageId());
        verify(messages).save(argThat(m -> m.getSender().equals("patient") && m.getContent().equals("question")));
        verify(attachments).save(argThat(a -> a.getMessage().getId().equals(10L)));
    }

    @Test void persistsPartialAnswerAsStoppedAndCannotOverwriteTerminalState() {
        ChatMessage assistant = new ChatMessage(session, "assistant", "", null, null, false, null);
        assistant.setGenerationStatus("replying");
        when(messages.findById(11L)).thenReturn(Optional.of(assistant));
        history.finishExchange(11L, new RagAnswer("partial", List.of(), List.of()), "stopped", true, List.of("group"));
        assertEquals("partial", assistant.getContent());
        assertEquals("stopped", assistant.getGenerationStatus());
        assertTrue(assistant.isEmergency());
        history.finishExchange(11L, new RagAnswer("late result", List.of(), List.of()), "sent", false, List.of());
        assertEquals("partial", assistant.getContent());
        assertThrows(IllegalArgumentException.class, () -> history.rateMessage(1L, 11L, "HELPFUL"));
    }

    @Test void retryReusesStoredQuestionAndInterruptedAnswer() {
        ChatMessage patient = new ChatMessage(session, "patient", "question", null, null, false, null);
        patient.setId(10L);
        ChatMessage assistant = new ChatMessage(session, "assistant", "partial", "[]", "[]", false, "[]");
        assistant.setId(11L);
        assistant.setGenerationStatus("stopped");
        when(messages.findBySessionIdAndClientRequestIdAndSender(7L, "A", "patient")).thenReturn(Optional.of(patient));
        when(messages.findBySessionIdAndClientRequestIdAndSender(7L, "A", "assistant")).thenReturn(Optional.of(assistant));
        var retry = history.startExchange(1L, 7L, "A", "question", List.of());
        assertEquals("stopped", retry.status());
        assertEquals("partial", retry.content());
        assertFalse(retry.created());
        verify(messages, never()).save(any());
    }
}
