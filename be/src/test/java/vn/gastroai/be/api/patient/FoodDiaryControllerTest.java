package vn.gastroai.be.api.patient;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.gastroai.be.application.patient.FoodDiaryService;
import vn.gastroai.be.application.patient.FoodSymptomCorrelationService;
import vn.gastroai.be.config.SecurityConfig;
import vn.gastroai.be.infrastructure.persistence.postgres.PatientRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.RevokedTokenRepository;
import vn.gastroai.be.infrastructure.security.JwtService;

import java.util.List;
import java.time.LocalDate;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Cung ly do @Import(SecurityConfig.class) nhu ChatControllerTest - @WebMvcTest khong tu nap
// SecurityConfig that cua app.
@WebMvcTest(FoodDiaryController.class)
@Import(SecurityConfig.class)
class FoodDiaryControllerTest {

        @Autowired
        private MockMvc mockMvc;

        @MockitoBean
        private FoodDiaryService foodDiaryService;

        @MockitoBean
        private FoodSymptomCorrelationService foodSymptomCorrelationService;

        @MockitoBean
        private JwtService jwtService;

        @MockitoBean
        private PatientRepository patientRepository;

        @MockitoBean
        private RevokedTokenRepository revokedTokenRepository;

        @Test
        @WithMockUser(username = "1", roles = "PATIENT")
        void listRejectsSizeAboveHundred() throws Exception {
                mockMvc.perform(get("/api/v1/patient/food-diary").with(csrf()).param("size", "1000"))
                                .andExpect(status().isBadRequest());
        }

        @Test
        @WithMockUser(username = "1", roles = "PATIENT")
        void listPassesDateAndSensitivityKeywordFilters() throws Exception {
                LocalDate date = LocalDate.of(2026, 11, 20);
                when(foodDiaryService.list(1L, 0, 20, date, "sua", 90, false))
                                .thenReturn(new FoodDiaryListResponse(List.of(), 0, 20, 0, 0));

                mockMvc.perform(get("/api/v1/patient/food-diary")
                                .param("date", "2026-11-20")
                                .param("keyword", "sua")
                                .param("days", "90")
                                .with(csrf()))
                                .andExpect(status().isOk());

                verify(foodDiaryService).list(1L, 0, 20, date, "sua", 90, false);
        }

        @Test
        @WithMockUser(username = "1", roles = "PATIENT")
        void listPassesWholeDishEvidenceFilter() throws Exception {
                when(foodDiaryService.list(1L, 0, 20, null, "Sữa chua", 30, true))
                                .thenReturn(new FoodDiaryListResponse(List.of(), 0, 20, 0, 0));
                mockMvc.perform(get("/api/v1/patient/food-diary")
                                .param("keyword", "Sữa chua").param("days", "30")
                                .param("exactFood", "true").with(csrf()))
                                .andExpect(status().isOk());
                verify(foodDiaryService).list(1L, 0, 20, null, "Sữa chua", 30, true);
        }

        @Test
        @WithMockUser(username = "1", roles = "PATIENT")
        void trendRejectsDaysAboveMax() throws Exception {
                mockMvc.perform(get("/api/v1/patient/food-diary/trend").with(csrf()).param("days", "100000000"))
                                .andExpect(status().isBadRequest());
        }

        @Test
        @WithMockUser(username = "1", roles = "PATIENT")
        void trendRejectsNonPositiveDays() throws Exception {
                mockMvc.perform(get("/api/v1/patient/food-diary/trend").with(csrf()).param("days", "0"))
                                .andExpect(status().isBadRequest());
        }

        @Test
        @WithMockUser(username = "1", roles = "PATIENT")
        void createRejectsFutureEatenAt() throws Exception {
                mockMvc.perform(post("/api/v1/patient/food-diary")
                                .with(csrf())
                                .contentType("application/json")
                                .content("{\"eatenAt\":\"2999-01-01T08:00:00Z\",\"description\":\"Pho bo\"}"))
                                .andExpect(status().isBadRequest());
        }

        // ===== UC0020 - thung rac (soft-delete) =====

        @Test
        @WithMockUser(username = "1", roles = "PATIENT")
        void trashReturnsOk() throws Exception {
                when(foodDiaryService.listTrash(1L, 0, 20))
                                .thenReturn(new FoodDiaryTrashPage(List.of(), 0, 20, 0, 0));

                mockMvc.perform(get("/api/v1/patient/food-diary/trash").with(csrf()))
                                .andExpect(status().isOk());
        }

        @Test
        @WithMockUser(username = "1", roles = "PATIENT")
        void trashRejectsOversizedPage() throws Exception {
                mockMvc.perform(get("/api/v1/patient/food-diary/trash?size=101").with(csrf()))
                                .andExpect(status().isBadRequest());
        }

        @Test
        @WithMockUser(username = "1", roles = "PATIENT")
        void restoreReturnsOkWhenWithinRetentionWindow() throws Exception {
                when(foodDiaryService.restore(1L, 99L)).thenReturn(
                                new FoodDiaryEntryResponse(99L, java.time.Instant.now(), "Pho bo", null, null, null,
                                                null));

                mockMvc.perform(post("/api/v1/patient/food-diary/99/restore").with(csrf()))
                                .andExpect(status().isOk());
        }

        @Test
        @WithMockUser(username = "1", roles = "PATIENT")
        void restoreReturnsConflictWhenPastRetentionWindow() throws Exception {
                when(foodDiaryService.restore(anyLong(), anyLong()))
                                .thenThrow(new IllegalStateException(
                                                "Mục này đã nằm trong thùng rác quá 30 ngày nên không thể khôi phục."));

                mockMvc.perform(post("/api/v1/patient/food-diary/99/restore").with(csrf()))
                                .andExpect(status().isConflict())
                                .andExpect(jsonPath("$.message").value(
                                                "Mục này đã nằm trong thùng rác quá 30 ngày nên không thể khôi phục."));
        }

        @Test
        @WithMockUser(username = "1", roles = "ADMIN")
        void trashRejectsAdminRole() throws Exception {
                mockMvc.perform(get("/api/v1/patient/food-diary/trash").with(csrf()))
                                .andExpect(status().isForbidden());
        }

        @Test
        @WithMockUser(username = "1", roles = "PATIENT")
        void sensitivityProfileReturnsOkWithDefaultDays() throws Exception {
                when(foodSymptomCorrelationService.analyze(1L, 90))
                                .thenReturn(new FoodSensitivityProfileResponse(true, 20, 90, 25.0, List.of(
                                                new FoodCorrelationItem("sua", 4, 3, 75.0))));

                mockMvc.perform(get("/api/v1/patient/food-diary/sensitivity-profile").with(csrf()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.hasEnoughData").value(true))
                                .andExpect(jsonPath("$.topCorrelations[0].foodKeyword").value("sua"));
        }

        @Test
        @WithMockUser(username = "1", roles = "PATIENT")
        void sensitivityProfileRejectsDaysOutOfRange() throws Exception {
                mockMvc.perform(get("/api/v1/patient/food-diary/sensitivity-profile").param("days", "0").with(csrf()))
                                .andExpect(status().isBadRequest());

                mockMvc.perform(get("/api/v1/patient/food-diary/sensitivity-profile").param("days", "366").with(csrf()))
                                .andExpect(status().isBadRequest());
        }

        @Test
        @WithMockUser(username = "1", roles = "ADMIN")
        void sensitivityProfileRejectsAdminRole() throws Exception {
                mockMvc.perform(get("/api/v1/patient/food-diary/sensitivity-profile").with(csrf()))
                                .andExpect(status().isForbidden());
        }
}
