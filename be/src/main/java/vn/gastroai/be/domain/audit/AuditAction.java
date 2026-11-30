package vn.gastroai.be.domain.audit;

public enum AuditAction {
    DOCUMENT_UPLOAD,
    DOCUMENT_REPLACE,
    DOCUMENT_NEW_VERSION,
    DOCUMENT_ACTIVATE_VERSION,
    DOCUMENT_APPROVE_CONTENT,
    DOCUMENT_UPDATE_INFO,
    DOCUMENT_PUBLISH,
    DOCUMENT_UNPUBLISH,
    DOCUMENT_DELETE_VERSION,
    DOCUMENT_DELETE,
    /** Bấm "Thử xử lý lại" một tài liệu bị lỗi số hoá. */
    DOCUMENT_RETRY,
    RBAC_ROLE_CHANGE,
    CMS_ACCOUNT_CREATE,
    CMS_ACCOUNT_LOCK,
    CMS_ACCOUNT_UNLOCK,
    PATIENT_LOCK,
    PATIENT_UNLOCK,
    PATIENT_DATA_VIEW,
    PASSWORD_CHANGE,
    CMS_LOGIN,
    /** Đăng nhập CMS không thành công (sai mật khẩu, email không tồn tại, tài khoản đang khoá). */
    CMS_LOGIN_FAILED,
    CMS_LOGOUT,
    SYSTEM_RESTORE,
    SYSTEM_RESTORE_FAILED,
    /** UC0057 - mỗi lần chạy sao lưu tự động. */
    SYSTEM_BACKUP,
    SYSTEM_BACKUP_FAILED,
    ANOMALY_DETECTED,
    ANOMALY_RULE_UPDATE,
    AUDIT_LOG_EXPORT,
    RUNTIME_CONFIG_UPDATE,
    TRIAGE_KEYWORD_CREATE,
    TRIAGE_KEYWORD_UPDATE,
    TRIAGE_KEYWORD_DELETE,
    TRIAGE_ALERT_CLAIM,
    TRIAGE_ALERT_RESOLVE,
    EMAIL_TEMPLATE_UPDATE,
    EMAIL_TEMPLATE_TEST_SEND,
    CONTENT_CREATE,
    CONTENT_UPDATE,
    CONTENT_DELETE,
    CONTENT_PUBLISH,
    CONTENT_UNPUBLISH,
    CONTENT_TOGGLE_ACTIVE,
    TRIAGE_ALERT_RELEASE,
    TRIAGE_ALERT_FALSE_ALARM,
    TRIAGE_ALERT_MESSAGE,
    /** SCR-AD-13: he thong chuyen "Can can thiep" (benh nhan im lang / bam Can ho tro). */
    TRIAGE_ALERT_ESCALATE,
    /** SCR-AD-13 failsafe: khong Admin nao xac nhan trong thoi han. */
    TRIAGE_ALERT_FAILSAFE,
    /** Admin ghi ket qua lien he nguoi than / benh nhan / 115. */
    TRIAGE_ALERT_CONTACT,
    /** Benh nhan tra loi "Ban co on khong?". */
    TRIAGE_ALERT_PATIENT_RESPONSE
}