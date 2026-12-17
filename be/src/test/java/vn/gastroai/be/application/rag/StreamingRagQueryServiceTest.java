package vn.gastroai.be.application.rag;

import org.junit.jupiter.api.Test;
import vn.gastroai.be.application.config.AppRuntimeConfigService;
import vn.gastroai.be.application.config.AppRuntimeConfigSnapshot;
import vn.gastroai.be.application.patient.PatientContextService;
import vn.gastroai.be.application.triage.TriageService;
import vn.gastroai.be.domain.triage.TriageResult;
import vn.gastroai.be.infrastructure.ai.GeminiChatClient;
import vn.gastroai.be.infrastructure.ai.GeminiEmbeddingClient;
import vn.gastroai.be.infrastructure.ai.GeminiStreamingChatClient;
import vn.gastroai.be.infrastructure.ai.ImagePart;
import vn.gastroai.be.infrastructure.rag.EmbeddingStore;

import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StreamingRagQueryServiceTest {

    @Test
    void streamAnswerRedactsDosageFromAttachedDocumentInSystemPrompt() {
        GeminiEmbeddingClient embeddingClient = mock(GeminiEmbeddingClient.class);
        EmbeddingStore embeddingStore = mock(EmbeddingStore.class);
        GeminiStreamingChatClient streamingChatClient = mock(GeminiStreamingChatClient.class);
        GeminiChatClient chatClient = mock(GeminiChatClient.class);
        TriageService triageService = mock(TriageService.class);

        float[] queryVector = {0.1f, 0.2f};
        when(triageService.check(anyString())).thenReturn(TriageResult.safe());
        when(embeddingClient.embed(anyString())).thenReturn(queryVector);
        when(embeddingStore.findTopK(queryVector, 5)).thenReturn(List.of());

        doAnswer(invocation -> {
            Consumer<String> onToken = invocation.getArgument(3);
            onToken.accept("Ban nen di kham de duoc ke don phu hop.");
            return null;
        }).when(streamingChatClient).generateStream(anyString(), anyString(), any(), any());

        StreamingRagQueryService service = serviceWithTopK(
                embeddingClient, embeddingStore, streamingChatClient, chatClient, triageService, 5);

        service.streamAnswer(
                "Thuoc nay uong lieu bao nhieu?",
                List.of(),
                "Amitriptyline 25mg/ngay vao buoi toi.",
                token -> { },
                triage -> { }
        );

        // System prompt dua cho Gemini streaming phai da duoc che lieu, khong chi
        // hien thi cho nguoi dung ma con phai loc ngay tu dau vao cua model.
        verify(streamingChatClient).generateStream(
                argThat(systemPrompt -> !systemPrompt.contains("25mg")),
                eq("Thuoc nay uong lieu bao nhieu?"),
                eq(List.of()),
                any());
    }

    @Test
    void streamAnswerPassesImagesThroughToStreamingClient() {
        GeminiEmbeddingClient embeddingClient = mock(GeminiEmbeddingClient.class);
        EmbeddingStore embeddingStore = mock(EmbeddingStore.class);
        GeminiStreamingChatClient streamingChatClient = mock(GeminiStreamingChatClient.class);
        GeminiChatClient chatClient = mock(GeminiChatClient.class);
        TriageService triageService = mock(TriageService.class);

        float[] queryVector = {0.1f, 0.2f};
        when(triageService.check(anyString())).thenReturn(TriageResult.safe());
        when(embeddingClient.embed(anyString())).thenReturn(queryVector);
        when(embeddingStore.findTopK(queryVector, 5)).thenReturn(List.of());

        doAnswer(invocation -> {
            Consumer<String> onToken = invocation.getArgument(3);
            onToken.accept("Day la mo ta anh.");
            return null;
        }).when(streamingChatClient).generateStream(anyString(), anyString(), any(), any());

        StreamingRagQueryService service = serviceWithTopK(
                embeddingClient, embeddingStore, streamingChatClient, chatClient, triageService, 5);

        List<ImagePart> images = List.of(new ImagePart("image/png", "AQID"));

        StreamingRagQueryService.StreamingResult result = service.streamAnswer(
                "Day la vet gi tren da?",
                images,
                null,
                token -> { },
                triage -> { }
        );

        assertEquals("Day la mo ta anh.", result.answer());
        verify(streamingChatClient).generateStream(anyString(), eq("Day la vet gi tren da?"), eq(images), any());
    }

    @Test
    void cancellationAfterMainStreamSkipsRelatedQuestionsAndSourceRewriting() {
        GeminiEmbeddingClient embedding = mock(GeminiEmbeddingClient.class);
        EmbeddingStore store = mock(EmbeddingStore.class);
        GeminiStreamingChatClient stream = mock(GeminiStreamingChatClient.class);
        GeminiChatClient chat = mock(GeminiChatClient.class);
        TriageService triage = mock(TriageService.class);
        when(triage.check(anyString())).thenReturn(TriageResult.safe());
        when(embedding.embed(anyString())).thenReturn(new float[]{1});
        when(store.findTopK(any(), eq(5))).thenReturn(List.of());
        var cancellation = new vn.gastroai.be.application.chat.GenerationCancellation();
        doAnswer(call -> { cancellation.cancel(); return null; })
                .when(stream).generateStream(anyString(), anyString(), any(), any());
        var service = serviceWithTopK(embedding, store, stream, chat, triage, 5);
        try (cancellation) {
            cancellation.bind();
            org.junit.jupiter.api.Assertions.assertThrows(java.util.concurrent.CancellationException.class,
                    () -> service.streamAnswer("question", token -> {}, checked -> {}));
        }
        org.mockito.Mockito.verifyNoInteractions(chat);
    }

    @Test
    void eachNewQuestionRetrievesItsOwnDocuments() {
        GeminiEmbeddingClient embedding = mock(GeminiEmbeddingClient.class);
        EmbeddingStore store = mock(EmbeddingStore.class);
        GeminiStreamingChatClient stream = mock(GeminiStreamingChatClient.class);
        GeminiChatClient chat = mock(GeminiChatClient.class);
        TriageService triage = mock(TriageService.class);
        when(triage.check(anyString())).thenReturn(TriageResult.safe());
        float[] a = {1};
        float[] b = {2};
        when(embedding.embed("A")).thenReturn(a);
        when(embedding.embed("B")).thenReturn(b);
        when(store.findTopK(any(), eq(5))).thenReturn(List.of());
        var service = serviceWithTopK(embedding, store, stream, chat, triage, 5);
        service.streamAnswer("A", token -> {}, checked -> {});
        service.streamAnswer("B", token -> {}, checked -> {});
        verify(store).findTopK(a, 5);
        verify(store).findTopK(b, 5);
        verify(stream).generateStream(anyString(), eq("B"), any(), any());
    }

    /** UC0059 - topK gio doc tu AppRuntimeConfigService thay vi hardcode - mock san 1 config co
     * dinh (threshold=null) cho cac test logic streaming o tren, vi chung khong nham kiem tra
     * UC0059. */
    private static StreamingRagQueryService serviceWithTopK(
            GeminiEmbeddingClient embeddingClient, EmbeddingStore embeddingStore,
            GeminiStreamingChatClient streamingChatClient, GeminiChatClient chatClient,
            TriageService triageService, int topK) {
        AppRuntimeConfigService configService = mock(AppRuntimeConfigService.class);
        when(configService.getConfig()).thenReturn(new AppRuntimeConfigSnapshot(topK, null, true, null, null));
        PatientContextService patientContextService = mock(PatientContextService.class);
        when(patientContextService.buildContext(any())).thenReturn("");
        return new StreamingRagQueryService(
                embeddingClient, embeddingStore, streamingChatClient, chatClient, triageService, configService,
                patientContextService);
    }
}