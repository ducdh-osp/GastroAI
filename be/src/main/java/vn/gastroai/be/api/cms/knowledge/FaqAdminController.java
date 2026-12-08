package vn.gastroai.be.api.cms.knowledge;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import vn.gastroai.be.application.audit.AuditLogService;
import vn.gastroai.be.application.knowledge.FaqAdminService;
import vn.gastroai.be.domain.admin.Admin;
import vn.gastroai.be.domain.audit.AuditAction;
import vn.gastroai.be.infrastructure.persistence.mysql.AdminRepository;

import java.util.List;

@RestController
@RequestMapping("/api/v1/cms/faqs")
public class FaqAdminController {

    private static final String TARGET = "FAQ";
    private static final int MAX_QUESTION_IN_LOG = 120;

    private final FaqAdminService faqAdminService;
    private final AuditLogService auditLogService;
    private final AdminRepository adminRepository;

    public FaqAdminController(FaqAdminService faqAdminService,
                              AuditLogService auditLogService,
                              AdminRepository adminRepository) {
        this.faqAdminService = faqAdminService;
        this.auditLogService = auditLogService;
        this.adminRepository = adminRepository;
    }

    @GetMapping
    public ResponseEntity<CmsFaqPageResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Boolean published,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(faqAdminService.list(q, category, published, page, size));
    }

    @GetMapping("/categories")
    public ResponseEntity<List<String>> getCategories() {
        return ResponseEntity.ok(faqAdminService.getCategories());
    }

    @GetMapping("/{id}")
    public ResponseEntity<CmsFaqResponse> get(@PathVariable Long id) {
        return ResponseEntity.ok(faqAdminService.get(id));
    }

    @PostMapping
    public ResponseEntity<CmsFaqResponse> create(
            @Valid @RequestBody CmsFaqRequest request,
            Authentication authentication) {
        boolean hasReviewerInput = request.medicalReviewer() != null && !request.medicalReviewer().isBlank();
        if (!canApproveContent(authentication)
                && (hasReviewerInput || Boolean.TRUE.equals(request.published()))) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Tài khoản biên soạn không có quyền duyệt hoặc xuất bản FAQ");
        }
        CmsFaqRequest effective = request;
        if (hasReviewerInput) {
            String boundReviewer = resolveAuthenticatedReviewer(authentication, request.medicalReviewer());
            effective = new CmsFaqRequest(
                    request.question(),
                    request.answer(),
                    request.category(),
                    request.sortOrder(),
                    request.published(),
                    boundReviewer,
                    request.version()
            );
        }
        CmsFaqResponse created = faqAdminService.create(effective);
        auditLogService.record(AuditAction.CONTENT_CREATE, TARGET, created.id(),
                quote(created.question()) + (created.published() ? " · đăng ngay" : " · bản nháp"));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<CmsFaqResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody CmsFaqRequest request,
            Authentication authentication
    ) {
        CmsFaqResponse before = faqAdminService.get(id);
        boolean hasReviewerInput = request.medicalReviewer() != null && !request.medicalReviewer().isBlank();
        if (!canApproveContent(authentication)
                && (before.published() || hasReviewerInput || Boolean.TRUE.equals(request.published()))) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    before.published()
                            ? "Tài khoản biên soạn không có quyền chỉnh sửa FAQ đã xuất bản"
                            : "Tài khoản biên soạn không có quyền duyệt hoặc xuất bản FAQ");
        }

        CmsFaqRequest effective = request;
        if (hasReviewerInput) {
            String boundReviewer = resolveAuthenticatedReviewer(authentication, request.medicalReviewer());
            effective = new CmsFaqRequest(
                    request.question(),
                    request.answer(),
                    request.category(),
                    request.sortOrder(),
                    request.published(),
                    boundReviewer,
                    request.version()
            );
        }

        CmsFaqResponse after = faqAdminService.update(id, effective);
        auditLogService.record(AuditAction.CONTENT_UPDATE, TARGET, id, describeUpdate(before, after));
        return ResponseEntity.ok(after);
    }

    private boolean canApproveContent(Authentication authentication) {
        if (authentication == null) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())
                        || "ROLE_CONTENT_EDITOR".equals(a.getAuthority()));
    }

    @PatchMapping("/{id}/publish")
    public ResponseEntity<CmsFaqResponse> setPublished(
            @PathVariable Long id,
            @Valid @RequestBody CmsFaqPublishRequest request,
            Authentication authentication
    ) {
        CmsFaqPublishRequest effective = request;
        if (Boolean.TRUE.equals(request.published())) {
            String boundReviewer = resolveAuthenticatedReviewer(authentication, request.medicalReviewer());
            effective = new CmsFaqPublishRequest(true, boundReviewer, request.version());
        }
        CmsFaqResponse result = faqAdminService.setPublished(id, effective);
        String detail = quote(result.question());
        if (result.published() && result.medicalReviewer() != null) {
            detail += " · người duyệt: " + result.medicalReviewer();
        }
        auditLogService.record(Boolean.TRUE.equals(request.published())
                ? AuditAction.CONTENT_PUBLISH : AuditAction.CONTENT_UNPUBLISH, TARGET, id, detail);
        return ResponseEntity.ok(result);
    }

    private String resolveAuthenticatedReviewer(Authentication authentication, String fallback) {
        if (authentication != null && authentication.getName() != null) {
            try {
                Long adminId = Long.valueOf(authentication.getName());
                Admin admin = adminRepository.findById(adminId).orElse(null);
                if (admin != null) {
                    String name = admin.getFullName() != null && !admin.getFullName().isBlank()
                            ? admin.getFullName().trim()
                            : admin.getEmail();
                    return name + " (" + admin.getEmail() + ")";
                }
            } catch (NumberFormatException ignored) {
                // Non-numeric principal (e.g. unit/WebMvcTest mock user)
            }
        }
        return fallback;
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, Authentication authentication) {
        CmsFaqResponse before = faqAdminService.get(id);
        if (!canApproveContent(authentication) && before.published()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Tài khoản biên soạn không có quyền xóa FAQ đã xuất bản");
        }
        faqAdminService.delete(id);
        auditLogService.record(AuditAction.CONTENT_DELETE, TARGET, id, quote(before.question()));
        return ResponseEntity.noContent().build();
    }

    static String describeUpdate(CmsFaqResponse before, CmsFaqResponse after) {
        String detail = before.question().equals(after.question())
                ? quote(after.question())
                : "Câu hỏi: " + quote(before.question()) + " → " + quote(after.question());
        if (before.published() && !after.published()) {
            detail += " · tự gỡ khỏi bệnh nhân (sửa nội dung chưa có người duyệt)";
        }
        return detail;
    }

    static String quote(String question) {
        String shortQuestion = question.length() <= MAX_QUESTION_IN_LOG
                ? question
                : question.substring(0, MAX_QUESTION_IN_LOG) + "…";
        return "«" + shortQuestion + "»";
    }
}