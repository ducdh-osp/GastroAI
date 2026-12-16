package vn.gastroai.be.api.cms.evaluation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.gastroai.be.application.evaluation.RagEvaluationService;
import vn.gastroai.be.application.evaluation.RagEvaluationService.RagEvaluationReport;
import vn.gastroai.be.application.evaluation.TriageEvaluationService;
import vn.gastroai.be.application.evaluation.TriageEvaluationService.TriageEvaluationReport;
import vn.gastroai.be.config.SecurityConfig;
import vn.gastroai.be.infrastructure.persistence.postgres.PatientRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.RevokedTokenRepository;
import vn.gastroai.be.infrastructure.security.JwtService;

import org.springframework.http.MediaType;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CmsEvaluationController.class)
@Import(SecurityConfig.class)
@DisplayName("CmsEvaluationController HTTP & Role-Gate Tests")
class CmsEvaluationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TriageEvaluationService triageEvaluationService;

    @MockitoBean
    private RagEvaluationService ragEvaluationService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private PatientRepository patientRepository;

    @MockitoBean
    private RevokedTokenRepository revokedTokenRepository;

    private TriageEvaluationReport mockTriageReport() {
        return new TriageEvaluationReport(
                20, 15, 5, 15, 0, 1, 4,
                1.0, 0.20, 0.80, 0.9375, 0.95, 0.9677, 0.9868,
                List.of(), List.of(), Instant.now()
        );
    }

    private RagEvaluationReport mockRagReport() {
        return new RagEvaluationReport(
                36, 5, 34, 36, 36,
                0.9444, 1.0, 1.0, 0.9722,
                0.80, 1.0, 0.875, 45.2,
                "VECTOR", "DATABASE", null,
                List.of(), Instant.now(), 183
        );
    }

    @Test
    @WithMockUser(username = "1", roles = "ADMIN")
    void getSummary_returnsOkForAdmin() throws Exception {
        when(triageEvaluationService.getLatestReport()).thenReturn(mockTriageReport());
        when(ragEvaluationService.getLatestReport()).thenReturn(mockRagReport());

        mockMvc.perform(get("/api/v1/cms/evaluation/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.triageSensitivityRecall").value(1.0))
                .andExpect(jsonPath("$.ragHitRateAt1").value(0.9444))
                .andExpect(jsonPath("$.ragTotalDocuments").value(183))
                .andExpect(jsonPath("$.ragRetrievalMode").value("VECTOR"))
                .andExpect(jsonPath("$.ragDataSource").value("DATABASE"));
    }

    @Test
    @WithMockUser(username = "2", roles = "CONTENT_EDITOR")
    void getSummary_rejectsContentEditor() throws Exception {
        mockMvc.perform(get("/api/v1/cms/evaluation/summary"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "3", roles = "PATIENT")
    void getSummary_rejectsPatientRole() throws Exception {
        mockMvc.perform(get("/api/v1/cms/evaluation/summary"))
                .andExpect(status().isForbidden());
    }

    @Test
    void getSummary_rejectsUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/cms/evaluation/summary"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "1", roles = "ADMIN")
    void getTriageReport_returnsOkForAdmin() throws Exception {
        when(triageEvaluationService.getLatestReport()).thenReturn(mockTriageReport());

        mockMvc.perform(get("/api/v1/cms/evaluation/triage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCases").value(20))
                .andExpect(jsonPath("$.sensitivityRecall").value(1.0));
    }

    @Test
    @WithMockUser(username = "1", roles = "ADMIN")
    void runTriageEvaluation_invokesServiceAndReturnsReport() throws Exception {
        when(triageEvaluationService.evaluate()).thenReturn(mockTriageReport());

        mockMvc.perform(post("/api/v1/cms/evaluation/triage/run").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sensitivityRecall").value(1.0));

        verify(triageEvaluationService).evaluate();
    }

    @Test
    @WithMockUser(username = "1", roles = "ADMIN")
    void getRagReport_returnsOkForAdmin() throws Exception {
        when(ragEvaluationService.getLatestReport()).thenReturn(mockRagReport());

        mockMvc.perform(get("/api/v1/cms/evaluation/rag"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalQueries").value(36))
                .andExpect(jsonPath("$.totalDocuments").value(183))
                .andExpect(jsonPath("$.hitRateAt1").value(0.9444))
                .andExpect(jsonPath("$.retrievalMode").value("VECTOR"))
                .andExpect(jsonPath("$.dataSource").value("DATABASE"));
    }

    @Test
    @WithMockUser(username = "1", roles = "ADMIN")
    void runRagEvaluation_passesTopKParameterToService() throws Exception {
        when(ragEvaluationService.evaluate(eq(7))).thenReturn(mockRagReport());

        mockMvc.perform(post("/api/v1/cms/evaluation/rag/run").with(csrf()).param("topK", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hitRateAt1").value(0.9444));

        verify(ragEvaluationService).evaluate(7);
    }

    @Test
    @WithMockUser(username = "1", roles = "ADMIN")
    void runRagEvaluation_rejectsOutOfRangeTopKWithBadRequest() throws Exception {
        when(ragEvaluationService.evaluate(eq(999)))
                .thenThrow(new IllegalArgumentException("topK phải nằm trong khoảng 1..50"));

        mockMvc.perform(post("/api/v1/cms/evaluation/rag/run").with(csrf()).param("topK", "999"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "3", roles = "PATIENT")
    void runRagEvaluation_rejectsPatientRole() throws Exception {
        mockMvc.perform(post("/api/v1/cms/evaluation/rag/run").with(csrf()).param("topK", "5"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "1", roles = "ADMIN")
    void addTriageCases_returnsOkForAdmin() throws Exception {
        when(triageEvaluationService.addCustomCases(anyList())).thenReturn(mockTriageReport());

        String body = """
                {
                  "cases": [
                    {
                      "id": "TC-ADD-01",
                      "query": "Tôi bị nôn ra máu tươi kèm chóng mặt",
                      "expectedEmergency": true,
                      "category": "XUẤT HUYẾT TIÊU HÓA",
                      "notes": "Ca test custom"
                    }
                  ]
                }
                """;

        mockMvc.perform(post("/api/v1/cms/evaluation/triage/cases")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCases").value(20));

        verify(triageEvaluationService).addCustomCases(anyList());
    }

    @Test
    @WithMockUser(username = "1", roles = "ADMIN")
    void addTriageCases_returnsBadRequestWhenEmpty() throws Exception {
        mockMvc.perform(post("/api/v1/cms/evaluation/triage/cases")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cases\": []}"))
                .andExpect(status().isBadRequest());

        verify(triageEvaluationService, never()).addCustomCases(anyList());
    }

    @Test
    @WithMockUser(username = "3", roles = "PATIENT")
    void addTriageCases_rejectsPatientRole() throws Exception {
        mockMvc.perform(post("/api/v1/cms/evaluation/triage/cases")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cases\": [{\"query\": \"Đau bụng\", \"expectedEmergency\": false, \"category\": \"TRIỆU CHỨNG THÔNG THƯỜNG\"}]}"))
                .andExpect(status().isForbidden());

        verify(triageEvaluationService, never()).addCustomCases(anyList());
    }

    @Test
    @WithMockUser(username = "1", roles = "ADMIN")
    void updateTriageCase_returnsOkForAdmin() throws Exception {
        when(triageEvaluationService.updateCase(eq("TC-XH-01"), any())).thenReturn(mockTriageReport());

        String body = """
                {
                  "id": "TC-XH-01",
                  "query": "Tôi bị nôn ra máu tươi rất nhiều",
                  "expectedEmergency": true,
                  "category": "XUẤT HUYẾT TIÊU HÓA",
                  "notes": "Đã cập nhật"
                }
                """;

        mockMvc.perform(put("/api/v1/cms/evaluation/triage/cases/TC-XH-01")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCases").value(20));

        verify(triageEvaluationService).updateCase(eq("TC-XH-01"), any());
    }

    @Test
    @WithMockUser(username = "3", roles = "PATIENT")
    void updateTriageCase_rejectsPatientRole() throws Exception {
        mockMvc.perform(put("/api/v1/cms/evaluation/triage/cases/TC-XH-01")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"TC-XH-01\",\"query\":\"Test\",\"expectedEmergency\":true,\"category\":\"XUẤT HUYẾT TIÊU HÓA\"}"))
                .andExpect(status().isForbidden());

        verify(triageEvaluationService, never()).updateCase(eq("TC-XH-01"), any());
    }

    @Test
    @WithMockUser(username = "1", roles = "ADMIN")
    void deleteTriageCase_returnsOkForAdmin() throws Exception {
        when(triageEvaluationService.deleteCustomCase("TC-ADD-01")).thenReturn(mockTriageReport());

        mockMvc.perform(delete("/api/v1/cms/evaluation/triage/cases/TC-ADD-01").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCases").value(20));

        verify(triageEvaluationService).deleteCustomCase("TC-ADD-01");
    }

    @Test
    @WithMockUser(username = "3", roles = "PATIENT")
    void deleteTriageCase_rejectsPatientRole() throws Exception {
        mockMvc.perform(delete("/api/v1/cms/evaluation/triage/cases/TC-ADD-01").with(csrf()))
                .andExpect(status().isForbidden());

        verify(triageEvaluationService, never()).deleteCustomCase("TC-ADD-01");
    }
}
