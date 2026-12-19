package vn.gastroai.be.api.cms.rbac;

import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.gastroai.be.application.admin.CmsRbacService;
import vn.gastroai.be.domain.audit.AuditAction;
import vn.gastroai.be.application.audit.AuditLogService;
import vn.gastroai.be.infrastructure.security.AdminWebSocketSessionRegistry;

/** UC0047 - chi ADMIN duoc xem va cap nhat vai tro CMS. */
@RestController
@RequestMapping("/api/v1/cms/rbac/accounts")
public class CmsRbacAdminController {
    private static final String AUDIT_TARGET = "ADMIN";

    private final CmsRbacService service;
    private final AuditLogService auditLogService;
    private final AdminWebSocketSessionRegistry webSocketSessions;

    public CmsRbacAdminController(CmsRbacService service, AuditLogService auditLogService,
                                  AdminWebSocketSessionRegistry webSocketSessions) {
        this.service = service;
        this.auditLogService = auditLogService;
        this.webSocketSessions = webSocketSessions;
    }

    @GetMapping
    public CmsAccountPageResponse list(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        validatePage(page, size);
        return service.list(q, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    @PutMapping("/{accountId}/role")
    public CmsAccountResponse assignRole(
            @PathVariable Long accountId,
            @Valid @RequestBody UpdateCmsAccountRoleRequest request,
            Authentication authentication) {
        Long actorId = resolveAccountId(authentication);
        CmsAccountResponse response = actorId != null
                ? service.assignRole(accountId, request.role(), actorId)
                : service.assignRole(accountId, request.role());
        auditLogService.record(AuditAction.RBAC_ROLE_CHANGE, AUDIT_TARGET, accountId,
                "Vai trò mới: " + request.role());
        // BUG-11: kenh realtime chi kiem tra quyen luc ket noi - dong lai de nguoi vua bi doi vai tro
        // khong nhan tiep su kien cua vai tro cu (giong doi mat khau). Goi sau khi service da commit.
        webSocketSessions.closeSessionsOfAccount(accountId);
        return response;
    }

    /** SCR-AD-14 - chi tao tren bang admins (4 vai tro moi deu nam o day). */
    @PostMapping
    public CmsAccountResponse create(@Valid @RequestBody CreateCmsAccountRequest request) {
        CmsAccountResponse response = service.createAccount(request);
        auditLogService.record(AuditAction.CMS_ACCOUNT_CREATE, AUDIT_TARGET, response.id(),
                "Tạo tài khoản mới, vai trò: " + response.role());
        return response;
    }

    /** SCR-AD-03/SCR-AD-14 - khoa/mo tai khoan nhan su CMS (chi bang admins). */
    @PutMapping("/{accountId}/lock")
    public CmsAccountResponse lock(@PathVariable Long accountId, Authentication authentication) {
        Long actorId = resolveAccountId(authentication);
        CmsAccountResponse response = actorId != null
                ? service.lock(accountId, actorId)
                : service.lock(accountId);
        // The service transaction has committed; revoke realtime access as well as HTTP sessions.
        webSocketSessions.closeSessionsOfAccount(accountId);
        auditLogService.record(AuditAction.CMS_ACCOUNT_LOCK, AUDIT_TARGET, accountId, null);
        return response;
    }

    @PutMapping("/{accountId}/unlock")
    public CmsAccountResponse unlock(@PathVariable Long accountId) {
        CmsAccountResponse response = service.unlock(accountId);
        auditLogService.record(AuditAction.CMS_ACCOUNT_UNLOCK, AUDIT_TARGET, accountId, null);
        return response;
    }

    private void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page >= 0 va size trong khoang 1..100");
        }
    }

    private static Long resolveAccountId(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return null;
        }
        try {
            return Long.valueOf(authentication.getName());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
