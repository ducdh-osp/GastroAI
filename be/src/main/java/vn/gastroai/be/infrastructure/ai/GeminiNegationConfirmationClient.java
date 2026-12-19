package vn.gastroai.be.infrastructure.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import vn.gastroai.be.config.GeminiProperties;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * UC0034 follow-up - lop xac nhan ngu nghia bang Gemini, dung cho truong hop TriageService.check()
 * da khop tu khoa KHAN CAP nhung cau co the dang bi PHU DINH o ngoai pham vi vai tu lien truoc
 * (gioi han da biet cua so khop cuc bo trong TriageService). CHI goi toi day khi da khop khan
 * cap - hiem, khong phai moi tin nhan - nen khong lam cham/phu thuoc Gemini cho da so chat binh
 * thuong.
 *
 * FAIL-OPEN TUYET DOI: bat ky loi, timeout, cau tra loi khong ro rang, hay cong tac
 * negation-confirmation-enabled=false deu tra ve false (tuc "khong xac nhan duoc la phu dinh")
 * - nghia la GIU NGUYEN canh bao nhu truoc khi co lop nay. Gemini cham/sap khong bao gio lam
 * MAT mot canh bao that, chi co the bo lo co hoi loai mot canh bao gia.
 */
@Component
public class GeminiNegationConfirmationClient {
    private static final Logger log = LoggerFactory.getLogger(GeminiNegationConfirmationClient.class);
    private static final long TIMEOUT_SECONDS = 4;
    private static final String NEGATED_TOKEN = "KHONG";
    private static final String SYSTEM_INSTRUCTION = """
            Ban la bo phan loai y dinh y te, CHI duoc tra loi dung mot tu, khong giai thich gi them.
            Doc tin nhan cua benh nhan va xac dinh: benh nhan co dang PHU DINH (khang dinh la KHONG/
            CHUA/HET gap) mot dau hieu canh bao y te khan cap hay khong (vd: non ra mau, dau bung du
            doi, kho tho, ngat xiu, khong di ngoai/di tieu duoc...).
            Neu benh nhan dang phu dinh/khang dinh la KHONG gap dau hieu do, tra loi dung 1 tu: KHONG
            Neu benh nhan dang mo ta la CO gap dau hieu do, hoac tin nhan khong ro rang, tra loi dung 1 tu: CO
            """;

    private final RestClient restClient;
    private final GeminiProperties properties;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public GeminiNegationConfirmationClient(RestClient geminiRestClient, GeminiProperties properties) {
        this.restClient = geminiRestClient;
        this.properties = properties;
    }

    /**
     * true CHI KHI Gemini tra loi ro rang la phu dinh, trong thoi gian cho phep. Moi truong hop
     * khac (cong tac tat, loi mang, Gemini qua tai/het han muc, timeout, cau tra loi khong phai
     * dung "KHONG") deu tra ve false - xem Javadoc class ve ly do fail-open nay la co chu dich.
     */
    public boolean isConfidentlyNegated(String message) {
        if (!properties.negationConfirmationEnabled()) {
            return false;
        }
        try {
            String reply = CompletableFuture.supplyAsync(() -> callGemini(message), executor)
                    .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return NEGATED_TOKEN.equals(cleanUp(reply));
        } catch (Exception exception) {
            log.warn("Khong xac nhan duoc phu dinh Triage qua Gemini, giu nguyen canh bao: {}: {}",
                    exception.getClass().getSimpleName(), exception.getMessage());
            return false;
        }
    }

    private String callGemini(String message) {
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", SYSTEM_INSTRUCTION))),
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(Map.of("text", message)))));

        GenerateResponse response = restClient.post()
                .uri("/models/{model}:generateContent", properties.chatModel())
                .body(body)
                .retrieve()
                .body(GenerateResponse.class);

        if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
            throw new IllegalStateException("Gemini khong tra ve cau tra loi nao");
        }
        return response.candidates().get(0).content().parts().get(0).text();
    }

    private static String cleanUp(String text) {
        return text == null ? "" : text.strip().toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
    }

    private record GenerateResponse(List<Candidate> candidates) {
    }

    private record Candidate(Content content) {
    }

    private record Content(List<Part> parts) {
    }

    private record Part(String text) {
    }
}
