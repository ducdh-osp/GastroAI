package vn.gastroai.be.api.cms.auth;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.BadCredentialsException;
import vn.gastroai.be.application.audit.AuditLogService;
import vn.gastroai.be.application.auth.AccountLockedException;
import vn.gastroai.be.application.auth.CmsAuthService;
import vn.gastroai.be.application.readmodel.CmsAuthResult;
import vn.gastroai.be.domain.audit.AuditAction;
import vn.gastroai.be.infrastructure.security.AdminWebSocketSessionRegistry;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** UC0052 - đăng nhập hỏng và đăng xuất CMS cũng phải vào nhật ký hệ thống. */
class CmsAuthControllerAuditTest {

    private final CmsAuthService cmsAuthService = mock(CmsAuthService.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final CmsAuthController controller = new CmsAuthController(
            cmsAuthService, auditLogService, mock(AdminWebSocketSessionRegistry.class));

    @Test
    void wrongPasswordIsAuditedAndStillReturnsTheSameError() {
        when(cmsAuthService.login(any(), any())).thenThrow(new BadCredentialsException("Email hoặc mật khẩu không đúng"));

        assertThrows(BadCredentialsException.class, () -> controller.login(
                new CmsLoginRequest("admin@gastroai.vn", "sai-mat-khau"), new MockHttpServletRequest()));

        verify(auditLogService).record(eq(AuditAction.CMS_LOGIN_FAILED), eq("ADMIN"), isNull(),
                contains("email=admin@gastroai.vn; lý do: sai email hoặc mật khẩu"));
        verify(auditLogService, never()).record(eq(AuditAction.CMS_LOGIN), anyString(), any(), any());
    }

    @Test
    void lockedAccountIsAuditedWithLockReason() {
        when(cmsAuthService.login(any(), any())).thenThrow(new AccountLockedException(Instant.now().plusSeconds(600)));

        assertThrows(AccountLockedException.class, () -> controller.login(
                new CmsLoginRequest("admin@gastroai.vn", "sai-mat-khau"), new MockHttpServletRequest()));

        verify(auditLogService).record(eq(AuditAction.CMS_LOGIN_FAILED), eq("ADMIN"), isNull(),
                contains("đang tạm khoá"));
    }

    @Test
    void successfulLoginIsAuditedAsBefore() {
        when(cmsAuthService.login(any(), any()))
                .thenReturn(new CmsAuthResult(7L, "admin@gastroai.vn", "Admin", "ADMIN"));

        controller.login(new CmsLoginRequest("admin@gastroai.vn", "dung-mat-khau"), new MockHttpServletRequest());

        verify(auditLogService).record(AuditAction.CMS_LOGIN, "ADMIN", 7L, null);
        verify(auditLogService, never()).record(eq(AuditAction.CMS_LOGIN_FAILED), anyString(), any(), any());
    }

    @Test
    void logoutIsAuditedBeforeTheSessionIsInvalidated() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CmsAuthService.AUTH_USER_ID, 7L);
        request.setSession(session);

        controller.logout(request);

        var order = inOrder(auditLogService, cmsAuthService);
        order.verify(auditLogService).record(AuditAction.CMS_LOGOUT, "ADMIN", 7L, null);
        order.verify(cmsAuthService).logout(request);
    }

    @Test
    void logoutWithoutSessionIsNotAudited() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        controller.logout(request);

        verify(auditLogService, never()).record(any(), anyString(), any(), any());
        verify(cmsAuthService).logout(request);
    }
}
