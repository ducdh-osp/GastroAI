package vn.gastroai.be.application.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.gastroai.be.application.support.ResourceNotFoundException;
import vn.gastroai.be.domain.auth.Patient;
import vn.gastroai.be.domain.chat.ChatAttachment;
import vn.gastroai.be.domain.chat.ChatSession;
import vn.gastroai.be.domain.chat.ChatMessage;
import vn.gastroai.be.infrastructure.filestorage.ChatAttachmentStorage;
import vn.gastroai.be.infrastructure.persistence.postgres.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatHistoryDeletionTest {
    @TempDir Path directory;
    private final ChatSessionRepository sessions = mock(ChatSessionRepository.class);
    private final ChatAttachmentRepository attachments = mock(ChatAttachmentRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private ChatHistoryService history;
    private ChatSession session;
    private Path file;

    @BeforeEach void setup() {
        var storage = new ChatAttachmentStorage(directory.toString());
        var stored = storage.store(new byte[] {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a}, "image/png");
        file = stored.path();
        history = new ChatHistoryService(sessions, messages,
                mock(MessageRatingRepository.class), mock(PatientRepository.class), attachments,
                new ObjectMapper(), storage);
        Patient patient = new Patient();
        patient.setId(1L);
        session = new ChatSession(patient, "test");
        session.setId(7L);
        when(sessions.findForUpdate(7L)).thenReturn(Optional.of(session));
        var attachment = new ChatAttachment();
        attachment.setStoredName(stored.storedName());
        when(attachments.findByMessageSessionId(7L)).thenReturn(List.of(attachment));
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach void cleanup() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @Test void deletesPhysicalFileOnlyAfterCommit() {
        history.deleteSession(1L, 7L);
        verify(sessions).delete(session);
        assertTrue(Files.exists(file));
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        assertFalse(Files.exists(file));
    }

    @Test void rollbackPreservesPhysicalFile() {
        history.deleteSession(1L, 7L);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        assertTrue(Files.exists(file));
    }

    @Test void otherPatientCannotDeleteFiles() {
        assertThrows(ResourceNotFoundException.class, () -> history.deleteSession(2L, 7L));
        verify(sessions, never()).delete(any());
        verifyNoInteractions(attachments);
        assertTrue(Files.exists(file));
    }

    @Test void cannotLinkAnUploadIfSessionWasDeletedConcurrently() {
        ChatMessage message = new ChatMessage();
        message.setSession(session);
        when(messages.findById(10L)).thenReturn(Optional.of(message));
        when(sessions.findForUpdate(7L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> history.saveAttachments(10L,
                List.of(new ChatAttachmentProcessor.AttachmentResult("file.png", "file.png", "image/png", 6))));
        verify(attachments, never()).save(any());
    }
}
