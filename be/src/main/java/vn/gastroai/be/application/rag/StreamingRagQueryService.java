package vn.gastroai.be.application.rag;

import vn.gastroai.be.application.chat.GenerationCancellation;

import org.springframework.stereotype.Service;
import vn.gastroai.be.application.config.AppRuntimeConfigService;
import vn.gastroai.be.application.config.AppRuntimeConfigSnapshot;
import vn.gastroai.be.application.patient.PatientContextService;
import vn.gastroai.be.infrastructure.ai.GeminiChatClient;
import vn.gastroai.be.infrastructure.ai.GeminiEmbeddingClient;
import vn.gastroai.be.infrastructure.ai.GeminiStreamingChatClient;
import vn.gastroai.be.infrastructure.ai.ImagePart;
import vn.gastroai.be.infrastructure.rag.EmbeddingStore;
import vn.gastroai.be.infrastructure.rag.SimilarChunk;
import vn.gastroai.be.application.triage.TriageService;
import vn.gastroai.be.domain.triage.TriageResult;

import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Service
public class StreamingRagQueryService {

    private final GeminiEmbeddingClient embeddingClient;
    private final EmbeddingStore embeddingStore;
    private final GeminiStreamingChatClient streamingChatClient;
    private final GeminiChatClient chatClient;
    private final TriageService triageService;
    private final AppRuntimeConfigService appRuntimeConfigService;
    private final PatientContextService patientContextService;

    public StreamingRagQueryService(
            GeminiEmbeddingClient embeddingClient,
            EmbeddingStore embeddingStore,
            GeminiStreamingChatClient streamingChatClient,
            GeminiChatClient chatClient,
            TriageService triageService,
            AppRuntimeConfigService appRuntimeConfigService,
            PatientContextService patientContextService
    ) {
        this.embeddingClient = embeddingClient;
        this.embeddingStore = embeddingStore;
        this.streamingChatClient = streamingChatClient;
        this.chatClient = chatClient;
        this.triageService = triageService;
        this.appRuntimeConfigService = appRuntimeConfigService;
        this.patientContextService = patientContextService;
    }

    public StreamingResult streamAnswer(
            String question,
            Consumer<String> onToken,
            Consumer<TriageResult> onTriageChecked
    ) {
        return streamAnswer(question, List.of(), null, onToken, onTriageChecked);
    }

    /** Khong co patientId (vd goi tu test/noi bo) - khong noi them ngu canh suc khoe ca nhan. */
    public StreamingResult streamAnswer(
            String question,
            List<ImagePart> images,
            String attachedDocumentText,
            Consumer<String> onToken,
            Consumer<TriageResult> onTriageChecked
    ) {
        return streamAnswer(question, images, attachedDocumentText, null, onToken, onTriageChecked);
    }

    /**
     * patientId: xem javadoc RagQueryService.answerWithSources(..., patientId) - noi them ngu
     * canh suc khoe ca nhan cua benh nhan dang hoi vao prompt, giong het luong khong streaming.
     */
    public StreamingResult streamAnswer(
            String question,
            List<ImagePart> images,
            String attachedDocumentText,
            Long patientId,
            Consumer<String> onToken,
            Consumer<TriageResult> onTriageChecked
    ) {
        GenerationCancellation.checkpoint();
        TriageResult triageResult = triageService.check(question);

        onTriageChecked.accept(triageResult);

        GenerationCancellation.checkpoint();
        AppRuntimeConfigSnapshot config = appRuntimeConfigService.getConfig();
        GenerationCancellation.checkpoint();
        float[] queryVector = embeddingClient.embed(question);

        GenerationCancellation.checkpoint();
        List<SimilarChunk> context = RagQueryService.applySimilarityThreshold(
                embeddingStore.findTopK(queryVector, config.ragTopK()), config.ragSimilarityThreshold());

        GenerationCancellation.checkpoint();
        String attachmentContext = RagQueryService.buildAttachmentContext(attachedDocumentText)
                + patientContextService.buildContext(patientId);

        String systemPrompt;

        if (context.isEmpty()) {
            systemPrompt = SYSTEM_PROMPT_NO_CONTEXT + attachmentContext;
        } else {
            String contextText = context.stream()
                    .map(chunk -> "- " + DosageRedactor.redact(chunk.content()))
                    .collect(Collectors.joining("\n"));
            systemPrompt = SYSTEM_PROMPT_PREFIX + contextText + attachmentContext;
        }

        StringBuilder answer = new StringBuilder();

        GenerationCancellation.checkpoint();
        streamingChatClient.generateStream(
                systemPrompt,
                question,
                images,
                token -> {
                    answer.append(token);
                    onToken.accept(token);
                }
        );

        GenerationCancellation.checkpoint();
        List<String> relatedQuestions = generateRelatedQuestions(question, answer.toString());
        // Viet lai nguon THAM KHAO sau khi stream xong (khong lam cham thoi diem bat dau stream
        // cau tra loi chinh) - xem RagQueryService.buildSources().
        GenerationCancellation.checkpoint();
        List<RagSource> sources = RagQueryService.buildSources(chatClient, context);

        GenerationCancellation.checkpoint();
        return new StreamingResult(
                answer.toString(),
                sources,
                relatedQuestions,
                triageResult.emergency(),
                triageResult.matchedGroups()
        );
    }

    private List<String> generateRelatedQuestions(String question, String answer) {
        try {
            String userPrompt = "Cau hoi: " + question + "\nCau tra loi: " + answer;

            String raw = chatClient.generate(SYSTEM_PROMPT_RELATED_QUESTIONS, userPrompt);

            return raw.lines()
                    .map(line -> line.replaceFirst("^[-*\\d.)\\s]+", "").trim())
                    .filter(line -> !line.isBlank())
                    .limit(3)
                    .toList();

        } catch (RuntimeException exception) {
            GenerationCancellation.checkpoint();
            return List.of();
        }
    }

    private static final String SYSTEM_PROMPT_PREFIX = """
            Ban la tro ly AI cua GastroAI, chuyen tu van ve suc khoe tieu hoa. CHI tra loi dua \
            tren ngu canh duoc cung cap ben duoi, khong tu bia them thong tin y khoa. Neu ngu \
            canh khong du de tra loi, hay noi ro dieu do va khuyen nguoi dung gap bac si. Luon \
            nhac nguoi dung day chi la thong tin tham khao, khong thay the chan doan y te.

            Ngu canh co the trich tu tai lieu chuyen mon danh cho bac si (phac do dieu tri), \
            KHONG danh cho benh nhan tu ap dung. Neu ngu canh co lieu luong thuoc cu the (so mg, \
            so vien/ngay, so lan/ngay...), TUYET DOI khong doc lai nguyen lieu do cho nguoi dung. \
            Chi noi chung la can dung thuoc theo dung chi dinh cua bac si/duoc si, va khuyen \
            nguoi dung hoi truc tiep bac si/duoc si de biet lieu luong chinh xac phu hop voi ho.

            Ngu canh:
            """;

    private static final String SYSTEM_PROMPT_NO_CONTEXT = """
            Ban la tro ly AI cua GastroAI, chuyen tu van ve suc khoe tieu hoa. Kho tri thuc \
            hien chua co tai lieu nao lien quan. Hay noi ro la chua co du lieu de tra loi \
            chinh xac, va khuyen nguoi dung gap bac si neu can thiet. Khong tu bia thong tin y khoa.
            """;

    private static final String SYSTEM_PROMPT_RELATED_QUESTIONS = """
            Dua tren cau hoi va cau tra loi tu van suc khoe tieu hoa duoi day, hay de xuat dung \
            3 cau hoi lien quan ma nguoi dung co the muon hoi tiep. Moi cau hoi ngan gon, viet \
            tren 1 dong rieng, KHONG danh so, KHONG them giai thich hay ky tu nao khac ngoai \
            chinh cau hoi.
            """;

    public record StreamingResult(
            String answer,
            List<RagSource> sources,
            List<String> relatedQuestions,
            boolean emergency,
            List<String> matchedGroups
    ) {
    }
}