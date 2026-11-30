package vn.gastroai.be.infrastructure.backup;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import vn.gastroai.be.config.BackupProperties;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

@Service
public class RestoreService {

    private static final Logger log =
            LoggerFactory.getLogger(RestoreService.class);

    private final BackupProperties backupProperties;
    private final ProcessExecutor processExecutor;

    public RestoreService(BackupProperties backupProperties, ProcessExecutor processExecutor) {
        this.backupProperties = backupProperties;
        this.processExecutor = processExecutor;
    }

    public RestoreResult restoreAll() {
        // Kiểm tra đủ cả 2 bản sao lưu TRƯỚC khi ghi đè bất cứ thứ gì: khôi phục 1 CSDL rồi
        // mới phát hiện CSDL kia không có bản sao lưu sẽ để 2 CSDL lệch thời điểm với nhau.
        Path postgresBackup;
        Path mysqlBackup;
        try {
            postgresBackup = findLatestBackup("postgres_");
            mysqlBackup = findLatestBackup("mysql_");
        } catch (IllegalStateException e) {
            log.error("Khong doc duoc thu muc sao luu, khong khoi phuc gi", e);
            return new RestoreResult(false, e.getMessage(), false, e.getMessage());
        }
        if (postgresBackup == null || mysqlBackup == null) {
            String postgresError = postgresBackup == null
                    ? "Không tìm thấy bản sao lưu PostgreSQL (postgres_*.sql) trong " + backupDirectory()
                    : "Chưa khôi phục vì thiếu bản sao lưu MySQL";
            String mysqlError = mysqlBackup == null
                    ? "Không tìm thấy bản sao lưu MySQL (mysql_*.sql) trong " + backupDirectory()
                    : "Chưa khôi phục vì thiếu bản sao lưu PostgreSQL";
            log.error("Thieu ban sao luu, khong khoi phuc gi. postgres={}, mysql={}", postgresBackup, mysqlBackup);
            return new RestoreResult(false, postgresError, false, mysqlError);
        }
        if (!backupDay(postgresBackup).equals(backupDay(mysqlBackup))) {
            // Vd hôm qua MySQL sao lưu lỗi: 2 bản mới nhất khác ngày, dữ liệu 2 bên sẽ lệch nhau.
            log.warn("Hai ban sao luu moi nhat khac ngay: {} va {}. Du lieu 2 CSDL se lech thoi diem.",
                    postgresBackup.getFileName(), mysqlBackup.getFileName());
        }

        boolean postgresOk = true;
        String postgresError = null;
        try {
            restorePostgres(postgresBackup);
        } catch (Exception e) {
            log.error("PostgreSQL restore failed", e);
            postgresOk = false;
            postgresError = e.getMessage();
        }

        boolean mysqlOk = true;
        String mysqlError = null;
        try {
            restoreMysql(mysqlBackup);
        } catch (Exception e) {
            log.error("MySQL restore failed", e);
            mysqlOk = false;
            mysqlError = e.getMessage();
        }

        log.info("Database restore process completed.");

        return new RestoreResult(postgresOk, postgresError, mysqlOk, mysqlError);
    }

    private Path backupDirectory() {
        return Path.of(backupProperties.directory()).toAbsolutePath();
    }

    /** "postgres_20261127_020000.sql" -> "20261127". */
    private static String backupDay(Path backupFile) {
        String name = backupFile.getFileName().toString();
        int start = name.indexOf('_') + 1;
        return name.length() >= start + 8 ? name.substring(start, start + 8) : name;
    }

    private void restorePostgres(Path backupFile) {
        var postgres = backupProperties.postgres();

        Path filteredFile = filterExtensionStatements(backupFile);
        try {
            ProcessBuilder processBuilder = new ProcessBuilder(
                    "psql",
                    "-h", "localhost",
                    "-p", postgres.port() + "",
                    "-U", postgres.username(),
                    "-d", postgres.database(),
                    "-q",
                    "-v", "ON_ERROR_STOP=1",
                    "-f", filteredFile.toString()
            );
            processBuilder.environment().put(
                    "PGPASSWORD",
                    postgres.password()
            );

            processExecutor.run(processBuilder, "PostgreSQL restore", null);
            log.info("PostgreSQL restore completed from {}", backupFile.getFileName());
        } finally {
            try {
                Files.deleteIfExists(filteredFile);
            } catch (IOException e) {
                log.warn("Khong xoa duoc file backup tam {}: {}", filteredFile, e.getMessage());
            }
        }
    }
    private Path filterExtensionStatements(Path backupFile) {
        try {
            Path tempFile = Files.createTempFile("postgres-restore-", ".sql");
            try (BufferedReader reader = Files.newBufferedReader(backupFile, StandardCharsets.UTF_8);
                 BufferedWriter writer = Files.newBufferedWriter(tempFile, StandardCharsets.UTF_8)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.stripLeading();
                    if (trimmed.startsWith("DROP EXTENSION")
                            || trimmed.startsWith("CREATE EXTENSION")
                            || trimmed.startsWith("COMMENT ON EXTENSION")) {
                        continue;
                    }
                    writer.write(line);
                    writer.newLine();
                }
            }
            return tempFile;
        } catch (IOException e) {
            throw new IllegalStateException("Khong the loc file backup Postgres truoc khi restore", e);
        }
    }


    private void restoreMysql(Path backupFile) {
        var mysql = backupProperties.mysql();

        ProcessBuilder processBuilder = new ProcessBuilder(
                "mysql",
                "-h", "localhost",
                "-P", mysql.port() + "",
                "-u", mysql.username(),
                mysql.database()
        );
        processBuilder.environment().put(
                "MYSQL_PWD",
                mysql.password());

        byte[] sql;
        try {
            sql = Files.readAllBytes(backupFile);
        } catch (IOException e) {
            throw new IllegalStateException("Khong doc duoc file backup MySQL: " + backupFile, e);
        }

        processExecutor.run(processBuilder, "MySQL restore", sql);
        log.info("MySQL restore completed from {}", backupFile.getFileName());
    }


    private Path findLatestBackup(String prefix) {
        try (var files = Files.list(
                Path.of(backupProperties.directory())
        )) {
            return files
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().startsWith(prefix))
                    .filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .max(Path::compareTo)
                    .orElse(null);
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Không đọc được thư mục sao lưu " + backupDirectory(),
                    e
            );
        }
    }
}