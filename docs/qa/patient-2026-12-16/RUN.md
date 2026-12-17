# Chạy lại bộ kiểm thử Patient

**Sau đồng bộ dev:** đọc [POST_SYNC.md](POST_SYNC.md) trước khi chạy backend. Các đường dẫn/schema bên dưới ghi lại môi trường QA ban đầu; JAR mới dùng V73 phải chạy với schema mới. Trên máy này đã có cấu hình phù hợp tại `be/target/patient-qa-sync/qa.properties`, schema `qa_patient_20261217_sync`. Khởi động JAR từ thư mục đó thay cho `be/target/patient-qa`. Không dùng lại schema public hoặc schema QA cũ đã áp dụng V71 chat.

Bộ này là kiểm thử thăm dò có thể chạy lại trên môi trường QA local; có các ca chủ động tạo dữ liệu không hợp lệ, thu hồi token và khóa tài khoản QA. Chạy các suite mutation **tuần tự**, realtime/lockout cuối cùng. Kết quả JSON là nguồn đánh giá PASS/FAIL; không chỉ nhìn exit code của bản script thăm dò.

## Môi trường đã dùng

- Windows, JDK 23 trên máy kiểm thử, Node, Maven wrapper, PostgreSQL 18 có pgvector, MySQL 8.
- Backend package: `be/target/be-0.0.1-SNAPSHOT.jar`.
- PostgreSQL DB `gastroai`, schema `qa_patient_20261216`. Flyway bootstrap 90 migration đến V71, gồm dữ liệu RAG mẫu lớn.
- MySQL dev `gastroai_admin` V23. Để tái chạy độc lập hoàn toàn, chuẩn bị DB MySQL QA riêng với cùng migrations; luồng Patient có thể ghi audit vào MySQL.
- File cấu hình local đã dùng: `be/target/patient-qa/qa.properties`. File chứa cấu hình môi trường, được Git ignore.
- Backend 8091; frontend 5181; SMTP capture 1026; model stub 8092. Kiểm tra cổng trống trước khi khởi động lại.
- Chrome: `C:/Program Files/Google/Chrome/Application/chrome.exe`. Các script dùng Playwright từ npm cache của máy; có thể đặt `QA_PLAYWRIGHT` thành đường dẫn package Playwright phù hợp.

Các thuộc tính quan trọng trong `qa.properties`:

```properties
server.port=8091
app.datasource.postgres.url=jdbc:postgresql://localhost:5432/gastroai?currentSchema=qa_patient_20261216,public
app.datasource.postgres.username=<local user>
app.datasource.postgres.password=<local password>
app.datasource.mysql.url=jdbc:mysql://localhost:3306/<QA database>?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC
app.datasource.mysql.username=<local user>
app.datasource.mysql.password=<local password>
app.cors.allowed-origin=http://localhost:5181,http://127.0.0.1:5181
spring.mail.host=127.0.0.1
spring.mail.port=1026
spring.mail.username=
spring.mail.password=
spring.mail.properties.mail.smtp.auth=false
spring.mail.properties.mail.smtp.starttls.enable=false
spring.mail.properties.mail.smtp.ssl.enable=false
app.mail.worker-delay-ms=500
app.mail.verification-base-url=http://localhost:5181/verify-email
app.mail.reset-password-base-url=http://localhost:5181/reset-password
app.mail.application-base-url=http://localhost:5181
app.gemini.base-url=http://127.0.0.1:8092/v1beta
app.gemini.api-key=qa-stub-key
app.security.unverified-account.cleanup-cron=-
app.security.login.cleanup-cron=-
app.security.revoked-token.cleanup-cron=-
app.journal.trash-purge-cron=-
app.notification.journal-reminder-cron=-
app.notification.medication-reminder-cron=-
app.triage.timer-delay-ms=3600000
logging.file.name=./qa-backend.log
```

## Khởi động

Từ root repo, chạy support server trong terminal riêng:

```powershell
node docs/qa/patient-2026-12-16/support-server.cjs
```

Từ `be`, build package:

```powershell
.\mvnw.cmd -q -DskipTests package
```

Từ `be/target/patient-qa`, chạy backend trong terminal riêng:

```powershell
java -jar ../be-0.0.1-SNAPSHOT.jar --spring.config.additional-location=file:./qa.properties
```

Từ `fe`, chạy frontend trong terminal riêng:

```powershell
$env:VITE_API_BASE_URL='http://localhost:8091/api/v1'
node node_modules/vite/bin/vite.js --host 127.0.0.1 --port 5181
```

## Thực thi tuần tự từ root repo

```powershell
node docs/qa/patient-2026-12-16/api-suite.cjs
node docs/qa/patient-2026-12-16/api-edge-suite.cjs
node docs/qa/patient-2026-12-16/ui-suite.cjs
node docs/qa/patient-2026-12-16/ui-functional.cjs
node docs/qa/patient-2026-12-16/realtime-suite.cjs
```

`api-suite` tạo tài khoản riêng có tên duy nhất mỗi lượt, xác thực bằng SMTP capture và lưu credentials vào `be/target/patient-qa/accounts.json`. Những suite sau phụ thuộc file này và PDF mẫu do API suite tạo. Không đưa file credentials, raw mail hoặc log chứa token lên Git. Realtime suite khóa QA B ở cuối; muốn chạy lại ownership sau đó, tạo bộ tài khoản mới qua API suite hoặc reset riêng QA B bằng luồng email capture.

Script UI có assertion theo contract của snapshot này. Khi UI/DTO thay đổi, đối chiếu lại locator/response trước khi ghi defect sản phẩm. Lần chạy mới ghi đè file `*-results.json`; lưu bản kết quả cũ nếu cần so sánh.

## Các kiểm tra nền đã chạy

Từ `be`:

```powershell
.\mvnw.cmd -q test
$env:RUN_DB_IT='true'
.\mvnw.cmd -q '-Dtest=EmbeddingStoreStatusFilterIT' '-Dspring.config.additional-location=file:./target/patient-qa/qa.properties' '-Dlogging.file.name=target/patient-qa/qa-it.log' test
```

Từ `fe`:

```powershell
npm run build
npm run lint
node --experimental-strip-types --test tests/*.test.mjs
```

PDF: render tất cả trang của `health-report.pdf` và `chat-report.pdf` bằng PyMuPDF, kiểm tra ảnh và text. Bộ ảnh đã kiểm tra nằm trong `evidence/`; lỗi ngắt trang là đánh giá trực quan, không phải assertion của browser.

Chỉ dừng các process QA do lượt chạy này khởi động. Dịch vụ ứng dụng người dùng ở 8080/5173 nằm ngoài bộ kiểm thử này.
