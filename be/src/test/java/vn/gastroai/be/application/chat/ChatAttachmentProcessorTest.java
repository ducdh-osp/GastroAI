package vn.gastroai.be.application.chat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import vn.gastroai.be.application.document.DocumentExtractionService;
import vn.gastroai.be.application.document.ExtractionException;
import vn.gastroai.be.infrastructure.filestorage.ChatAttachmentStorage;

import java.nio.file.Path;
import java.nio.file.Files;
import java.io.IOException;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChatAttachmentProcessorTest {

    private final ChatAttachmentStorage storage = mock(ChatAttachmentStorage.class);
    private final DocumentExtractionService extractionService = mock(DocumentExtractionService.class);
    private final ChatAttachmentProcessor processor = new ChatAttachmentProcessor(storage, extractionService);

    @Test
    void imageAttachmentBecomesImagePartNotDocumentText() {
        byte[] bytes = {1, 2, 3, 4};
        MockMultipartFile file = new MockMultipartFile("files", "anh.jpg", "image/jpeg", bytes);
        when(storage.store(bytes, "image/jpeg"))
                .thenReturn(new ChatAttachmentStorage.StoredFile("uuid.jpg", Path.of("/tmp/uuid.jpg"), "image/jpeg"));

        ChatAttachmentProcessor.ProcessedAttachments result = processor.process(List.of(file));

        assertEquals(1, result.images().size());
        assertEquals("image/jpeg", result.images().get(0).mimeType());
        assertEquals(Base64.getEncoder().encodeToString(bytes), result.images().get(0).base64Data());
        assertTrue(result.documentText().isBlank());
        assertEquals(1, result.attachments().size());
        assertEquals("anh.jpg", result.attachments().get(0).originalFilename());
    }

    @Test
    void pdfAttachmentExtractsTextIntoDocumentContext() {
        byte[] bytes = "noi dung pdf gia lap".getBytes();
        MockMultipartFile file = new MockMultipartFile("files", "ho-so.pdf", "application/pdf", bytes);
        Path storedPath = Path.of("/tmp/uuid.pdf");
        when(storage.store(bytes, "application/pdf"))
                .thenReturn(new ChatAttachmentStorage.StoredFile("uuid.pdf", storedPath, "application/pdf"));
        when(extractionService.extract(storedPath)).thenReturn("Benh nhan co tien su dau da day.");

        ChatAttachmentProcessor.ProcessedAttachments result = processor.process(List.of(file));

        assertTrue(result.images().isEmpty());
        assertTrue(result.documentText().contains("ho-so.pdf"));
        assertTrue(result.documentText().contains("Benh nhan co tien su dau da day."));
    }

    @Test
    void extractionFailureAddsNoticeInsteadOfThrowing() {
        byte[] bytes = "pdf scan khong co text".getBytes();
        MockMultipartFile file = new MockMultipartFile("files", "scan.pdf", "application/pdf", bytes);
        Path storedPath = Path.of("/tmp/uuid2.pdf");
        when(storage.store(bytes, "application/pdf"))
                .thenReturn(new ChatAttachmentStorage.StoredFile("uuid2.pdf", storedPath, "application/pdf"));
        when(extractionService.extract(storedPath)).thenThrow(new ExtractionException("khong co text"));

        ChatAttachmentProcessor.ProcessedAttachments result = processor.process(List.of(file));

        assertTrue(result.documentText().contains("Khong doc duoc noi dung"));
        assertEquals(1, result.attachments().size());
    }

    @Test
    void rejectsMoreThanFiveFilesPerMessage() {
        MockMultipartFile file = new MockMultipartFile("files", "x.jpg", "image/jpeg", new byte[]{1});
        List<MockMultipartFile> sixFiles = List.of(file, file, file, file, file, file);

        assertThrows(IllegalArgumentException.class, () -> processor.process(List.copyOf(sixFiles)));
    }

    @Test
    void skipsEmptyFilesSilently() {
        MockMultipartFile empty = new MockMultipartFile("files", "", "application/octet-stream", new byte[0]);

        ChatAttachmentProcessor.ProcessedAttachments result = processor.process(List.of(empty));

        assertTrue(result.attachments().isEmpty());
        assertTrue(result.images().isEmpty());
    }

    @Test
    void discardCallsDeleteForEachAttachment() {
        List<ChatAttachmentProcessor.AttachmentResult> attachments = List.of(
                new ChatAttachmentProcessor.AttachmentResult("uuid1.jpg", "anh1.jpg", "image/jpeg", 4),
                new ChatAttachmentProcessor.AttachmentResult("uuid2.pdf", "ho-so.pdf", "application/pdf", 10));

        processor.discard(attachments);

        verify(storage, times(1)).delete("uuid1.jpg");
        verify(storage, times(1)).delete("uuid2.pdf");
    }

    @Test
    void invalidLaterFileRemovesOnlyFilesFromFailedRequest(@TempDir Path directory) throws IOException {
        ChatAttachmentStorage realStorage = new ChatAttachmentStorage(directory.toString());
        ChatAttachmentProcessor realProcessor = new ChatAttachmentProcessor(realStorage, extractionService);
        byte[] png = {(byte) 0x89, 0x50, 0x4e, 0x47, 1, 2, 3};
        var existing = realStorage.store(png, "image/png");
        var valid = new MockMultipartFile("files", "valid.png", "image/png", png);
        var invalid = new MockMultipartFile("files", "fake.png", "image/png", new byte[]{1, 2, 3});

        assertThrows(IllegalArgumentException.class, () -> realProcessor.process(List.of(valid, valid, invalid)));

        try (var storedFiles = Files.list(directory.resolve("chat-attachments"))) {
            assertEquals(List.of(existing.path()), storedFiles.toList());
        }
        assertTrue(Files.exists(existing.path()));
    }

    @Test
    void readFailureOfLaterFileCleansUpEarlierFiles() throws IOException {
        byte[] bytes = {1, 2, 3};
        var valid = new MockMultipartFile("files", "valid.png", "image/png", bytes);
        var unreadable = new MockMultipartFile("files", "broken.png", "image/png", bytes) {
            @Override
            public byte[] getBytes() throws IOException {
                throw new IOException("Cannot read request body");
            }
        };
        when(storage.store(bytes, "image/png"))
                .thenReturn(new ChatAttachmentStorage.StoredFile("saved.png", Path.of("saved.png"), "image/png"));

        assertThrows(IllegalStateException.class, () -> processor.process(List.of(valid, unreadable)));

        verify(storage).delete("saved.png");
    }

    @Test
    void unexpectedExtractionFailureCleansUpStoredDocument() {
        byte[] bytes = {1, 2, 3};
        var file = new MockMultipartFile("files", "document.pdf", "application/pdf", bytes);
        var path = Path.of("saved.pdf");
        when(storage.store(bytes, "application/pdf"))
                .thenReturn(new ChatAttachmentStorage.StoredFile("saved.pdf", path, "application/pdf"));
        when(extractionService.extract(path)).thenThrow(new IllegalStateException("Unexpected extraction failure"));

        assertThrows(IllegalStateException.class, () -> processor.process(List.of(file)));

        verify(storage).delete("saved.pdf");
    }
}
