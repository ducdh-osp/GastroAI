package vn.gastroai.be.api.notification;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.gastroai.be.application.notification.AppNotificationService;
import vn.gastroai.be.application.notification.PatientNotificationSettingService;
import vn.gastroai.be.config.SecurityConfig;
import vn.gastroai.be.domain.notification.NotificationRecipientType;
import vn.gastroai.be.infrastructure.persistence.postgres.PatientRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.RevokedTokenRepository;
import vn.gastroai.be.infrastructure.security.JwtService;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PatientNotificationController.class)
@Import(SecurityConfig.class)
class PatientNotificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AppNotificationService notificationService;

    @MockitoBean
    private PatientNotificationSettingService settingService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private PatientRepository patientRepository;

    @MockitoBean
    private RevokedTokenRepository revokedTokenRepository;

    @Test
    @WithMockUser(username = "42", roles = "PATIENT")
    void deleteCollectionDeletesAllNotificationsWithoutParsingAPathId() throws Exception {
        mockMvc.perform(delete("/api/v1/patient/notifications").with(csrf()))
                .andExpect(status().isNoContent());

        verify(notificationService).deleteAll(NotificationRecipientType.PATIENT, 42L);
    }

    @Test
    @WithMockUser(username = "42", roles = "PATIENT")
    void deleteItemStillUsesNumericNotificationId() throws Exception {
        mockMvc.perform(delete("/api/v1/patient/notifications/7").with(csrf()))
                .andExpect(status().isNoContent());

        verify(notificationService).delete(7L, NotificationRecipientType.PATIENT, 42L);
    }

    @Test
    @WithMockUser(username = "42", roles = "PATIENT")
    void getSettingsReturnsPatientPreferences() throws Exception {
        when(settingService.getSettings(42L)).thenReturn(
                new PatientNotificationSettingResponse(true, false, true, false, Instant.now()));

        mockMvc.perform(get("/api/v1/patient/notifications/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.medicationReminderEnabled").value(true))
                .andExpect(jsonPath("$.journalReminderEnabled").value(false))
                .andExpect(jsonPath("$.systemBroadcastEnabled").value(true))
                .andExpect(jsonPath("$.securityAlertEnabled").value(false));

        verify(settingService).getSettings(42L);
    }

    @Test
    @WithMockUser(username = "42", roles = "PATIENT")
    void updateSettingsPersistsAllFourToggles() throws Exception {
        PatientNotificationSettingRequest expectedReq =
                new PatientNotificationSettingRequest(false, true, false, true);
        when(settingService.updateSettings(eq(42L), eq(expectedReq)))
                .thenReturn(new PatientNotificationSettingResponse(false, true, false, true, Instant.now()));

        mockMvc.perform(put("/api/v1/patient/notifications/settings")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "medicationReminderEnabled": false,
                                  "journalReminderEnabled": true,
                                  "systemBroadcastEnabled": false,
                                  "securityAlertEnabled": true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.medicationReminderEnabled").value(false))
                .andExpect(jsonPath("$.journalReminderEnabled").value(true))
                .andExpect(jsonPath("$.systemBroadcastEnabled").value(false))
                .andExpect(jsonPath("$.securityAlertEnabled").value(true));

        verify(settingService).updateSettings(42L, expectedReq);
    }

    @Test
    @WithMockUser(username = "42", roles = "PATIENT")
    void updateSettingsRejectsMissingBooleanField() throws Exception {
        mockMvc.perform(put("/api/v1/patient/notifications/settings")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "medicationReminderEnabled": false,
                                  "journalReminderEnabled": true,
                                  "systemBroadcastEnabled": false
                                }
                                """))
                .andExpect(status().isBadRequest());

        verify(settingService, never()).updateSettings(any(), any());
    }

    @Test
    void getSettingsRejectsUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/patient/notifications/settings"))
                .andExpect(status().isUnauthorized());
    }
}
