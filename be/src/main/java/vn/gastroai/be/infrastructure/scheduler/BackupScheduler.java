package vn.gastroai.be.infrastructure.scheduler;

import org.springframework.stereotype.Component;
import vn.gastroai.be.application.audit.AuditLogService;
import vn.gastroai.be.config.BackupProperties;
import vn.gastroai.be.domain.audit.AuditAction;
import org.springframework.scheduling.annotation.Scheduled;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


@Component
public class BackupScheduler {

    private static final DateTimeFormatter BACKUP_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final Logger logger = LoggerFactory.getLogger(BackupScheduler.class);
    /** Sao lưu chạy mỗi ngày lúc 2h; quá 26 giờ không có bản mới nghĩa là đã lỡ ít nhất 1 lần. */
    static final Duration MAX_BACKUP_AGE = Duration.ofHours(26);
    private static final int MAX_ERROR_LENGTH = 300;

    private final BackupProperties backupProperties;
    private final AuditLogService auditLogService;

    public BackupScheduler(BackupProperties backupProperties, AuditLogService auditLogService) {
        this.backupProperties = backupProperties;
        this.auditLogService = auditLogService;
    }

    // 1 lỗi ở CSDL này không được làm hỏng backup của CSDL kia — mỗi nhánh try/catch riêng.
    @Scheduled(cron = "0 0 2 * * ?", zone = "Asia/Ho_Chi_Minh") // Run daily at 2 AM
    public void backupAll() {
        backupAll(LocalDateTime.now().format(BACKUP_TIME_FORMAT), Instant.now());
    }

    /**
     * Một lần sao lưu đầy đủ. Kết quả luôn được ghi vào nhật ký hệ thống: thành công ghi
     * SYSTEM_BACKUP, có lỗi ghi SYSTEM_BACKUP_FAILED và bộ phát hiện bất thường báo ngay cho
     * Admin (UC0063) - trước đây lỗi chỉ nằm trong file log nên không ai biết.
     * Package-private để test truyền thời điểm vào.
     */
    void backupAll(String timestamp, Instant now) {
        logger.info("Starting database backup...");

        try {
            ensureBackupDirExists();
        } catch (Exception e) {
            logger.error("Cannot create backup directory:", e);
            recordFailure(false, false, List.of("Thư mục sao lưu: " + describe(e)));
            return;
        }

        List<String> errors = new ArrayList<>();
        boolean postgresOk = attempt("PostgreSQL", () -> backupPostgres(timestamp), errors);
        boolean mysqlOk = attempt("MySQL", () -> backupMysql(timestamp), errors);

        if (!postgresOk || !mysqlOk) {
            // Không dọn bản cũ khi lần này lỗi: nếu sao lưu hỏng nhiều ngày liền, dọn theo hạn
            // giữ sẽ xoá dần các bản tốt cuối cùng và thư mục sao lưu trống trơn.
            logger.warn("Bo qua don ban sao luu cu vi lan sao luu nay co loi.");
            recordFailure(postgresOk, mysqlOk, errors);
            return;
        }

        try {
            cleanupOldBackups(now);
        } catch (Exception e) {
            logger.error("Backup cleanup failed:", e);
        }

        auditLogService.record(AuditAction.SYSTEM_BACKUP, "SYSTEM", null,
                "Đã sao lưu postgres_" + timestamp + ".sql và mysql_" + timestamp + ".sql");
        logger.info("Database backup process completed.");
    }

    /**
     * Lưới an toàn khi chính lần sao lưu lỗi mà không ghi được nhật ký (vd cả MySQL lẫn
     * PostgreSQL cùng tắt lúc 2h sáng): 8h sáng kiểm tra lại, thiếu bản mới thì báo Admin.
     */
    @Scheduled(cron = "0 0 8 * * ?", zone = "Asia/Ho_Chi_Minh")
    public void checkRecentBackup() {
        checkRecentBackup(Instant.now());
    }

    void checkRecentBackup(Instant now) {
        Instant cutoff = now.minus(MAX_BACKUP_AGE);
        List<String> missing = new ArrayList<>();
        for (String prefix : List.of("postgres_", "mysql_")) {
            Optional<Instant> latest = latestBackupTime(prefix);
            if (latest.isEmpty() || latest.get().isBefore(cutoff)) {
                missing.add(prefix + "*.sql");
            }
        }
        if (missing.isEmpty()) {
            return;
        }
        String detail = "Không có bản sao lưu mới trong " + MAX_BACKUP_AGE.toHours() + " giờ qua: "
                + String.join(", ", missing) + " (thư mục " + getBackupDir().toAbsolutePath() + ")";
        logger.error(detail);
        auditLogService.record(AuditAction.SYSTEM_BACKUP_FAILED, "SYSTEM", null, detail);
    }

    private Optional<Instant> latestBackupTime(String prefix) {
        if (!Files.isDirectory(getBackupDir())) {
            return Optional.empty();
        }
        try (var files = Files.list(getBackupDir())) {
            return files
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().startsWith(prefix))
                    .filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .map(path -> {
                        try {
                            return Files.getLastModifiedTime(path).toInstant();
                        } catch (Exception e) {
                            return Instant.EPOCH;
                        }
                    })
                    .max(Instant::compareTo);
        } catch (Exception e) {
            logger.error("Cannot list backup directory {}", getBackupDir(), e);
            return Optional.empty();
        }
    }

    private boolean attempt(String databaseName, Runnable backup, List<String> errors) {
        try {
            backup.run();
            return true;
        } catch (Exception e) {
            logger.error("{} backup failed:", databaseName, e);
            errors.add(databaseName + ": " + describe(e));
            return false;
        }
    }

    private void recordFailure(boolean postgresOk, boolean mysqlOk, List<String> errors) {
        auditLogService.record(AuditAction.SYSTEM_BACKUP_FAILED, "SYSTEM", null,
                "postgresOk=" + postgresOk + ", mysqlOk=" + mysqlOk + "; " + String.join("; ", errors));
    }

    /** Ghép thông điệp của cả chuỗi nguyên nhân: lớp ngoài thường chỉ là "X backup failed". */
    private static String describe(Throwable error) {
        StringBuilder text = new StringBuilder();
        Throwable current = error;
        int depth = 0;
        while (current != null && depth < 3) {
            if (current.getMessage() != null && !text.toString().contains(current.getMessage())) {
                if (!text.isEmpty()) {
                    text.append(" <- ");
                }
                text.append(current.getMessage().strip());
            }
            current = current.getCause();
            depth++;
        }
        String result = text.isEmpty() ? error.getClass().getSimpleName() : text.toString();
        return result.length() > MAX_ERROR_LENGTH ? result.substring(0, MAX_ERROR_LENGTH) + "..." : result;
    }

    private Path getBackupDir() {
        return Path.of(backupProperties.directory());
    }

    private void ensureBackupDirExists() {
        try {
            Files.createDirectories(getBackupDir());
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Không tạo được thư mục sao lưu " + getBackupDir().toAbsolutePath(),
                    e);
        }
    }

    // Package-private để test thay bằng bản giả (máy chạy test không có pg_dump/mysqldump).
    void backupPostgres(String timestamp) {
        Path outputFile = getBackupDir()
                .resolve("postgres_" + timestamp + ".sql");

        var postgres = backupProperties.postgres();

        ProcessBuilder processBuilder = new ProcessBuilder(
                "pg_dump",
                "-h",
                "localhost",
                "-p",
                postgres.port() + "",
                "-U",
                postgres.username(),
                "--clean",
                "--if-exists",
                "-d",
                postgres.database());
        processBuilder.environment().put(
        "PGPASSWORD",
        postgres.password()
        );

        runBackupProcess(
                processBuilder,
                outputFile,
                "PostgreSQL");
    }

    void backupMysql(String timestamp) {
        Path outputFile = getBackupDir()
                .resolve("mysql_" + timestamp + ".sql");

        var mysql = backupProperties.mysql();

        ProcessBuilder processBuilder = new ProcessBuilder(
                "mysqldump",
                "-h",
                "localhost",
                "-P",
                mysql.port() + "",
                "-u",
                mysql.username(),
                "--no-tablespaces",
                "--add-drop-table",
                mysql.database());
        processBuilder.environment().put(
        "MYSQL_PWD",
        mysql.password());
        runBackupProcess(
                processBuilder,
                outputFile,
                "MySQL");
    }

    private void runBackupProcess(
            ProcessBuilder processBuilder,
            Path outputFile,
            String databaseName) {

        processBuilder.redirectErrorStream(false);

        Process process = null;

        try {
            process = processBuilder.start();
            Process currentProcess = process;

            StringBuilder errorOutput = new StringBuilder();
            Thread errorReader = new Thread(() -> {
                try {
                    errorOutput.append(new String(
                            currentProcess.getErrorStream().readAllBytes(),
                            StandardCharsets.UTF_8));
                } catch (Exception ignored) {
                    // Loi doc stderr khong che mat loi backup that - exitCode ben duoi van
                    // phat hien duoc.
                }
            });
            errorReader.start();

            try (InputStream input = process.getInputStream()) {
                Files.copy(input, outputFile, StandardCopyOption.REPLACE_EXISTING);
            }

            int exitCode = process.waitFor();
            errorReader.join();

            if (exitCode != 0) {
                // Lệnh dump thất bại giữa chừng vẫn có thể để lại file .sql dở dang trên
                // đĩa — xoá đi để không nhầm lẫn với 1 bản backup hợp lệ khi restore sau này.
                deleteBackupFile(outputFile);

                throw new IllegalStateException(
                        "lệnh sao lưu "
                                + databaseName
                                + " thoát với mã "
                                + exitCode
                                + (errorOutput.length() > 0 ? ": " + errorOutput : ""));
            }

            logger.info(
                    "{} backup completed: {}",
                    databaseName,
                    outputFile.toAbsolutePath());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            deleteBackupFile(outputFile);

            throw new IllegalStateException(
                    "Sao lưu " + databaseName + " bị ngắt giữa chừng",
                    e);

        } catch (Exception e) {
            deleteBackupFile(outputFile);

            throw new IllegalStateException(
                    "Sao lưu " + databaseName + " thất bại",
                    e);
        }
    }

    private void deleteBackupFile(Path outputFile) {
        try {
            Files.deleteIfExists(outputFile);
        } catch (Exception e) {
            logger.error(
            "Cannot delete failed backup file: {}",
            outputFile, e);
        }
    }

    // package-private (bo "private") de test tu truyen moc thoi gian "now" vao, khong phai luc
    // nao cung phu thuoc Instant.now() thuc te - xem BackupSchedulerTest.
    void cleanupOldBackups(Instant now) throws Exception {
        if (!Files.isDirectory(getBackupDir())) {
            // Thu muc backup chua ton tai (chua backup lan nao) - khong co gi de don.
            return;
        }

        if (backupProperties.retentionDays() <= 0) {
            // Khong chan truong hop nay thi ai do set BACKUP_RETENTION_DAYS=0 (hoac am) se xoa
            // sach toan bo backup hien co - do la cau hinh sai, khong phai y dinh "giu 0 ngay".
            logger.warn(
                    "retention-days={} khong hop le (phai > 0) - bo qua don backup cu.",
                    backupProperties.retentionDays());
            return;
        }

        Instant cutoff = now.minus(backupProperties.retentionDays(), ChronoUnit.DAYS);

        try (var files = Files.list(getBackupDir())) {
            files
                    .filter(Files::isRegularFile)
                    .filter(BackupScheduler::isBackupFile)
                    .forEach(path -> {
                        try {
                            Instant lastModified = Files.getLastModifiedTime(path).toInstant();
                            if (lastModified.isBefore(cutoff)) {
                                Files.delete(path);
                                logger.info("Deleted old backup file: {}", path.toAbsolutePath());
                            }
                        } catch (Exception e) {
                            logger.error("Cannot check/delete old backup file: {}", path, e);
                        }
                    });
        }
    }

    // Chi xoa dung file backup do chinh BackupScheduler tao ra (postgres_*.sql, mysql_*.sql),
    // khong xoa nham file .sql khac ai do de tam trong cung thu muc.
    private static boolean isBackupFile(Path path) {
        String name = path.getFileName().toString();
        return (name.startsWith("postgres_") || name.startsWith("mysql_")) && name.endsWith(".sql");
    }
}