package vn.gastroai.be.api.patient;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.gastroai.be.application.patient.AdherenceService;
import vn.gastroai.be.config.SecurityConfig;
import vn.gastroai.be.infrastructure.persistence.postgres.PatientRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.RevokedTokenRepository;
import vn.gastroai.be.infrastructure.security.JwtService;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdherenceController.class)
@Import(SecurityConfig.class)
class AdherenceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdherenceService adherenceService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private PatientRepository patientRepository;

    @MockitoBean
    private RevokedTokenRepository revokedTokenRepository;

    @Test
    @WithMockUser(username = "42", roles = "PATIENT")
    void adherence_defaultsTo30DaysForPatient() throws Exception {
        AdherenceResponse response = new AdherenceResponse(
                30, 5, 12, 18, 30, 60.0, true,
                List.of(new AdherenceDayPoint(LocalDate.of(2026, 12, 16), 1, 1, true)));
        when(adherenceService.compute(42L, 30)).thenReturn(response);

        mockMvc.perform(get("/api/v1/patient/adherence"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.windowDays").value(30))
                .andExpect(jsonPath("$.currentStreak").value(5))
                .andExpect(jsonPath("$.longestStreak").value(12))
                .andExpect(jsonPath("$.loggedDays").value(18))
                .andExpect(jsonPath("$.adherencePercent").value(60.0))
                .andExpect(jsonPath("$.loggedToday").value(true));

        verify(adherenceService).compute(42L, 30);
    }

    @Test
    @WithMockUser(username = "42", roles = "PATIENT")
    void adherence_acceptsCustomDaysWindow() throws Exception {
        when(adherenceService.compute(42L, 7)).thenReturn(
                new AdherenceResponse(7, 2, 2, 4, 7, 57.1, true, List.of()));

        mockMvc.perform(get("/api/v1/patient/adherence").param("days", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.windowDays").value(7));

        verify(adherenceService).compute(42L, 7);
    }

    @Test
    @WithMockUser(username = "42", roles = "PATIENT")
    void adherence_rejectsOutOfRangeDaysWithBadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/patient/adherence").param("days", "0"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/patient/adherence").param("days", "366"))
                .andExpect(status().isBadRequest());

        verify(adherenceService, never()).compute(anyLong(), anyInt());
    }

    @Test
    void adherence_rejectsUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/patient/adherence"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "1", roles = "ADMIN")
    void adherence_rejectsAdminRole() throws Exception {
        mockMvc.perform(get("/api/v1/patient/adherence"))
                .andExpect(status().isForbidden());
    }
}

