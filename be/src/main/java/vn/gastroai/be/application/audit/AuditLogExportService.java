package vn.gastroai.be.application.audit;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import vn.gastroai.be.api.cms.audit.AuditLogResponse;
import vn.gastroai.be.domain.audit.AuditAction;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** UC0064 - tao file CSV/Excel tu danh sach audit log da loc. */
@Service
public class AuditLogExportService {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    static final String[] HEADERS = {
            "Mã log", "Thời gian", "Vai trò", "Mã tài khoản", "Email",
            "Hành động", "Mã hành động", "Loại đối tượng", "Mã đối tượng",
            "Chi tiết", "Địa chỉ IP", "Vị trí ước tính", "Thiết bị"
    };

    private static final int[] COLUMN_WIDTHS = {10, 20, 14, 12, 30, 26, 26, 16, 22, 60, 18, 30, 50};

    public byte[] toCsv(List<AuditLogResponse> logs) {
        StringBuilder csv = new StringBuilder();
        csv.append('\uFEFF');
        appendCsvRow(csv, HEADERS);
        for (AuditLogResponse log : logs) {
            appendCsvRow(csv, toRow(log));
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    public byte[] toExcel(List<AuditLogResponse> logs) {
        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Nhật ký hoạt động");

            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                Cell cell = header.createCell(i);
                cell.setCellValue(HEADERS[i]);
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, COLUMN_WIDTHS[i] * 256);
            }

            int rowIndex = 1;
            for (AuditLogResponse log : logs) {
                Row row = sheet.createRow(rowIndex++);
                String[] values = toRow(log);
                for (int i = 0; i < values.length; i++) {
                    row.createCell(i).setCellValue(values[i]);
                }
            }

            sheet.createFreezePane(0, 1);
            sheet.setAutoFilter(new CellRangeAddress(0, Math.max(rowIndex - 1, 0), 0, HEADERS.length - 1));

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException("Không thể tạo file Excel nhật ký hoạt động", exception);
        }
    }

    String[] toRow(AuditLogResponse log) {
        return new String[] {
                String.valueOf(log.id()),
                TIME_FORMAT.format(log.occurredAt()),
                actorLabel(log.actorRole(), log.actorType()),
                log.actorId() == null ? "" : String.valueOf(log.actorId()),
                nullToEmpty(log.actorEmail()),
                actionLabel(log.action()),
                log.action().name(),
                nullToEmpty(log.targetType()),
                nullToEmpty(log.targetId()),
                nullToEmpty(log.detail()),
                isServerTask(log) ? SERVER_TASK_SOURCE : nullToEmpty(log.ipAddress()),
                nullToEmpty(log.ipLocation()),
                isServerTask(log) ? "" : nullToEmpty(log.userAgent())
        };
    }

    // Tác vụ nền (sao lưu tự động...) không có request HTTP nên lúc ghi IP/thiết bị là "unknown".
    // Chỉ đổi cách hiện trong file xuất, dữ liệu gốc trong DB giữ nguyên.
    static final String SERVER_TASK_SOURCE = "Máy chủ (tác vụ tự động)";

    private static boolean isServerTask(AuditLogResponse log) {
        return "SYSTEM".equals(log.actorType())
                && (log.ipAddress() == null || "unknown".equals(log.ipAddress()));
    }

    /** Nhãn tiếng Việt của hành động: dùng cho file xuất và cho chi tiết nhật ký 'Xuất ...'. */
    public static String actionLabel(AuditAction action) {
        return switch (action) {
            case DOCUMENT_UPLOAD -> "Tải lên tài liệu";
            case DOCUMENT_REPLACE -> "Tải bản thay thế";
            case DOCUMENT_NEW_VERSION -> "Tải phiên bản mới";
            case DOCUMENT_ACTIVATE_VERSION -> "Kích hoạt phiên bản";
            case DOCUMENT_APPROVE_CONTENT -> "Xác nhận nội dung tài liệu";
            case DOCUMENT_UPDATE_INFO -> "Đổi thông tin tài liệu";
            case DOCUMENT_PUBLISH -> "Đăng tài liệu";
            case DOCUMENT_UNPUBLISH -> "Gỡ tài liệu";
            case DOCUMENT_DELETE_VERSION -> "Xoá phiên bản";
            case DOCUMENT_DELETE -> "Xoá tài liệu";
            case DOCUMENT_RETRY -> "Thử xử lý lại tài liệu";
            case RBAC_ROLE_CHANGE -> "Đổi vai trò";
            case CMS_ACCOUNT_CREATE -> "Tạo tài khoản CMS";
            case CMS_ACCOUNT_LOCK -> "Khoá tài khoản CMS";
            case CMS_ACCOUNT_UNLOCK -> "Mở khoá tài khoản CMS";
            case PATIENT_LOCK -> "Khoá bệnh nhân";
            case PATIENT_UNLOCK -> "Mở khoá bệnh nhân";
            case PATIENT_DATA_VIEW -> "Xem dữ liệu bệnh nhân";
            case PASSWORD_CHANGE -> "Đổi mật khẩu";
            case CMS_LOGIN -> "Đăng nhập CMS";
            case CMS_LOGIN_FAILED -> "Đăng nhập CMS thất bại";
            case CMS_LOGOUT -> "Đăng xuất CMS";
            case SYSTEM_RESTORE -> "Khôi phục dữ liệu";
            case SYSTEM_RESTORE_FAILED -> "Khôi phục dữ liệu thất bại";
            case SYSTEM_BACKUP -> "Sao lưu tự động";
            case SYSTEM_BACKUP_FAILED -> "Sao lưu tự động thất bại";
            case ANOMALY_DETECTED -> "Cảnh báo bất thường";
            case ANOMALY_RULE_UPDATE -> "Sửa quy tắc cảnh báo";
            case AUDIT_LOG_EXPORT -> "Xuất nhật ký";
            case RUNTIME_CONFIG_UPDATE -> "Đổi cấu hình RAG/Triage";
            case TRIAGE_KEYWORD_CREATE -> "Thêm từ khoá cấp cứu";
            case TRIAGE_KEYWORD_UPDATE -> "Sửa từ khoá cấp cứu";
            case TRIAGE_KEYWORD_DELETE -> "Xoá từ khoá cấp cứu";
            case TRIAGE_ALERT_CLAIM -> "Tiếp nhận cảnh báo cấp cứu";
            case TRIAGE_ALERT_RESOLVE -> "Xử lý xong cảnh báo cấp cứu";
            case EMAIL_TEMPLATE_UPDATE -> "Sửa mẫu email";
            case EMAIL_TEMPLATE_TEST_SEND -> "Gửi thử mẫu email";
            case CONTENT_CREATE -> "Thêm nội dung";
            case CONTENT_UPDATE -> "Sửa nội dung";
            case CONTENT_DELETE -> "Xoá nội dung";
            case CONTENT_PUBLISH -> "Đăng nội dung";
            case CONTENT_UNPUBLISH -> "Gỡ nội dung";
            case CONTENT_TOGGLE_ACTIVE -> "Bật/tắt mục danh mục";
            case TRIAGE_ALERT_RELEASE -> "Trả lại cảnh báo cấp cứu";
            case TRIAGE_ALERT_FALSE_ALARM -> "Đánh dấu báo nhầm/spam";
            case TRIAGE_ALERT_MESSAGE -> "Nhắn tin cho bệnh nhân";
            case TRIAGE_ALERT_ESCALATE -> "Chuyển cảnh báo sang Cần can thiệp";
            case TRIAGE_ALERT_FAILSAFE -> "Failsafe cảnh báo khẩn cấp";
            case TRIAGE_ALERT_CONTACT -> "Ghi kết quả liên hệ khẩn cấp";
            case TRIAGE_ALERT_PATIENT_RESPONSE -> "Bệnh nhân trả lời hỏi thăm";
        };
    }

    private static String actorLabel(String actorRole, String actorType) {
        String value = actorRole != null ? actorRole : actorType;
        if (value == null) {
            return "";
        }
        return switch (value) {
            case "ADMIN" -> "Admin";
            case "CONTENT_EDITOR" -> "Biên tập";
            case "CONTENT_AUTHOR" -> "Cộng tác viên nội dung";
            case "OPERATIONS" -> "Giám sát vận hành";
            case "SYSTEM" -> "Hệ thống";
            default -> value;
        };
    }

    private static void appendCsvRow(StringBuilder csv, String[] values) {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                csv.append(',');
            }
            csv.append(escapeCsv(values[i]));
        }
        csv.append("\r\n");
    }

    static String escapeCsv(String value) {
        String safe = value;
        if (!safe.isEmpty() && "=+-@\t\r".indexOf(safe.charAt(0)) >= 0) {
            safe = "'" + safe;
        }
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            safe = "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}