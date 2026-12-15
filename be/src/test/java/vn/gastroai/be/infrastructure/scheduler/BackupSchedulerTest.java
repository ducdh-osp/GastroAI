package vn.gastroai.be.infrastructure.scheduler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vn.gastroai.be.application.audit.AuditLogService;
import vn.gastroai.be.config.BackupProperties;
import vn.gastroai.be.domain.audit.AuditAction;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class BackupSchedulerTest {

    private final AuditLogService auditLogService = mock(AuditLogService.class);

    private BackupProperties backupProperties(Path backupDir, int retentionDays) {
        return new BackupProperties(
                backupDir.toString(),
                retentionDays,
                new BackupProperties.DatabaseBackupProperties(null, "gastroai", "gastroai-pw", "gastroai", 5432),
                new BackupProperties.DatabaseBackupProperties(null, "gastroai", "gastroai-admin-pw", "gastroai_admin", 3306));
    }

    // Instant.now() that "age" dua tren, de test khong phu thuoc thoi diem chay test thuc te.
    private static final Instant NOW = Instant.parse("2026-10-04T00:00:00Z");

    private void setAge(Path file, int daysOld) throws IOException {
        Files.setLastModifiedTime(
                file,
                java.nio.file.attribute.FileTime.from(NOW.minus(daysOld, ChronoUnit.DAYS)));
    }

    @Test
    void deletesBackupFileOlderThanRetention(@TempDir Path backupDir) throws Exception {
        Path oldFile = backupDir.resolve("postgres_20260101_000000.sql");
        Files.writeString(oldFile, "-- cu");
        setAge(oldFile, 20);

        BackupScheduler scheduler = new BackupScheduler(backupProperties(backupDir, 14), auditLogService);
        scheduler.cleanupOldBackups(NOW);

        assertFalse(Files.exists(oldFile));
    }

    @Test
    void keepsBackupFileWithinRetention(@TempDir Path backupDir) throws Exception {
        Path recentFile = backupDir.resolve("postgres_20261001_000000.sql");
        Files.writeString(recentFile, "-- moi");
        setAge(recentFile, 3);

        BackupScheduler scheduler = new BackupScheduler(backupProperties(backupDir, 14), auditLogService);
        scheduler.cleanupOldBackups(NOW);

        assertTrue(Files.exists(recentFile));
    }

    @Test
    void keepsNonBackupSqlFileRegardlessOfAge(@TempDir Path backupDir) throws Exception {
        Path noteFile = backupDir.resolve("ghi-chu.sql");
        Files.writeString(noteFile, "-- khong phai file backup");
        setAge(noteFile, 20);

        BackupScheduler scheduler = new BackupScheduler(backupProperties(backupDir, 14), auditLogService);
        scheduler.cleanupOldBackups(NOW);

        assertTrue(Files.exists(noteFile));
    }

    @Test
    void doesNothingWhenBackupDirDoesNotExist(@TempDir Path backupDir) {
        Path missingDir = backupDir.resolve("khong-ton-tai");
        BackupScheduler scheduler = new BackupScheduler(backupProperties(missingDir, 14), auditLogService);

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(
                () -> scheduler.cleanupOldBackups(NOW));
    }

    @Test
    void deletesNothingWhenRetentionDaysIsZero(@TempDir Path backupDir) throws Exception {
        Path oldFile = backupDir.resolve("postgres_20260101_000000.sql");
        Files.writeString(oldFile, "-- cu");
        setAge(oldFile, 20);

        BackupScheduler scheduler = new BackupScheduler(backupProperties(backupDir, 0), auditLogService);
        scheduler.cleanupOldBackups(NOW);

        assertTrue(Files.exists(oldFile));
    }

    /** Bản giả không gọi pg_dump/mysqldump thật: mỗi CSDL thành công hoặc ném lỗi tuỳ cờ. */
    private BackupScheduler fakeScheduler(Path backupDir, boolean postgresFails, boolean mysqlFails) {
        return new BackupScheduler(backupProperties(backupDir, 14), auditLogService) {
            @Override
            void backupPostgres(String timestamp) {
                if (postgresFails) {
                    throw new IllegalStateException("Sao lưu PostgreSQL thất bại",
                            new IllegalStateException("lệnh sao lưu PostgreSQL thoát với mã 1: connection refused"));
                }
            }

            @Override
            void backupMysql(String timestamp) {
                if (mysqlFails) {
                    throw new IllegalStateException("Sao lưu MySQL thất bại");
                }
            }
        };
    }

    @Test
    void successfulBackupCleansOldFilesAndIsAudited(@TempDir Path backupDir) throws Exception {
        Path oldFile = backupDir.resolve("postgres_20260101_000000.sql");
        Files.writeString(oldFile, "-- cu");
        setAge(oldFile, 20);

        fakeScheduler(backupDir, false, false).backupAll("20261004_020000", NOW);

        assertFalse(Files.exists(oldFile));
        verify(auditLogService).record(eq(AuditAction.SYSTEM_BACKUP), eq("SYSTEM"), isNull(),
                contains("postgres_20261004_020000.sql"));
    }

    @Test
    void failedBackupKeepsOldFilesAndRecordsTheRealError(@TempDir Path backupDir) throws Exception {
        Path lastGoodFile = backupDir.resolve("postgres_20260101_000000.sql");
        Files.writeString(lastGoodFile, "-- ban tot cuoi cung");
        setAge(lastGoodFile, 20);

        fakeScheduler(backupDir, true, false).backupAll("20261004_020000", NOW);

        assertTrue(Files.exists(lastGoodFile));
        verify(auditLogService).record(eq(AuditAction.SYSTEM_BACKUP_FAILED), eq("SYSTEM"), isNull(),
                contains("connection refused"));
        verify(auditLogService, never()).record(eq(AuditAction.SYSTEM_BACKUP), any(), any(), anyString());
    }

    @Test
    void checkRecentBackupAlertsWhenNoBackupExists(@TempDir Path backupDir) {
        new BackupScheduler(backupProperties(backupDir, 14), auditLogService).checkRecentBackup(NOW);

        verify(auditLogService).record(eq(AuditAction.SYSTEM_BACKUP_FAILED), eq("SYSTEM"), isNull(),
                contains("postgres_*.sql, mysql_*.sql"));
    }

    @Test
    void checkRecentBackupIsQuietWhenBothBackupsAreFresh(@TempDir Path backupDir) throws Exception {
        Path postgres = backupDir.resolve("postgres_20261003_020000.sql");
        Path mysql = backupDir.resolve("mysql_20261003_020000.sql");
        Files.writeString(postgres, "-- moi");
        Files.writeString(mysql, "-- moi");
        setAge(postgres, 0);
        setAge(mysql, 0);

        new BackupScheduler(backupProperties(backupDir, 14), auditLogService).checkRecentBackup(NOW);

        verify(auditLogService, never()).record(any(), any(), any(), any());
    }

    @Test
    void checkRecentBackupAlertsWhenMysqlBackupIsStale(@TempDir Path backupDir) throws Exception {
        Path postgres = backupDir.resolve("postgres_20261003_020000.sql");
        Path mysql = backupDir.resolve("mysql_20260930_020000.sql");
        Files.writeString(postgres, "-- moi");
        Files.writeString(mysql, "-- cu");
        setAge(postgres, 0);
        setAge(mysql, 4);

        new BackupScheduler(backupProperties(backupDir, 14), auditLogService).checkRecentBackup(NOW);

        verify(auditLogService).record(eq(AuditAction.SYSTEM_BACKUP_FAILED), eq("SYSTEM"), isNull(),
                contains("mysql_*.sql"));
    }
}
