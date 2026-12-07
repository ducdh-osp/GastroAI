package vn.gastroai.be.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import vn.gastroai.be.api.cms.rbac.CmsRbacAdminController;
import vn.gastroai.be.application.admin.CmsRbacService;
import vn.gastroai.be.application.audit.AuditLogService;
import vn.gastroai.be.infrastructure.persistence.postgres.PatientRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.RevokedTokenRepository;
import vn.gastroai.be.infrastructure.security.AdminWebSocketSessionRegistry;
import vn.gastroai.be.infrastructure.security.JwtService;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CmsRbacAdminController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "app.cors.allowed-origin=http://localhost:5173, http://192.168.1.*:5173")
class CorsAllowedOriginsTest {
    @Autowired private MockMvc mockMvc;
    @MockitoBean private CmsRbacService service;
    @MockitoBean private AuditLogService auditLogService;
    @MockitoBean private AdminWebSocketSessionRegistry webSocketSessions;
    @MockitoBean private JwtService jwt;
    @MockitoBean private PatientRepository patients;
    @MockitoBean private RevokedTokenRepository revoked;

    @Test
    void localhostOriginIsAllowed() throws Exception {
        preflightFrom("http://localhost:5173")
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }

    @Test
    void lanOriginMatchingPatternIsAllowed() throws Exception {
        preflightFrom("http://192.168.1.25:5173")
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://192.168.1.25:5173"));
    }

    @Test
    void otherOriginIsRejected() throws Exception {
        preflightFrom("http://evil.example:5173")
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void sameIpOnOtherPortIsRejected() throws Exception {
        preflightFrom("http://192.168.1.25:3000")
                .andExpect(status().isForbidden());
    }

    private ResultActions preflightFrom(String origin) throws Exception {
        return mockMvc.perform(options("/api/v1/cms/rbac/accounts")
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "GET"));
    }
}
