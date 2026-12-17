# Báo cáo kiểm thử Patient — 17/12/2026

**Cập nhật sau yêu cầu chuyển nhánh:** đã đồng bộ `fix/patient-chat-interruption` với dev mới và chuyển migration chat sang V73. Phạm vi kiểm tra lại và lưu ý database local nằm trong [POST_SYNC.md](POST_SYNC.md). Các số liệu đầy đủ bên dưới thuộc snapshot QA trước đồng bộ.

**Kết luận: chưa đề nghị nghiệm thu bản đang kiểm thử.** Có 9 vấn đề được xác nhận, gồm **2 S2, 5 S3 và 2 S4**. Hai vấn đề ưu tiên là WebSocket tiếp tục nhận thông báo sau khi đăng xuất và cân nặng bị cắt mất phần thập phân khi lưu.

Đây là kiểm thử phân hệ Patient trên `dev` tại `84bec227fe81df0d2819c97747a6e9a0c5619101`, bao gồm thay đổi local về ngắt câu trả lời chat. Không có nhánh Git tên `Patient` trong danh sách local/remote đã kiểm tra. Phạm vi được hiểu là các chức năng dành cho bệnh nhân; không phải nghiệm thu toàn bộ CMS. Thư mục mang ngày bắt đầu kế hoạch 16/12; các kết quả tích hợp được thực thi ngày 17/12 theo giờ Việt Nam.

## Kết quả thực thi

| Lớp kiểm thử | Tổng | Đạt | Chưa đạt | Bằng chứng |
|---|---:|---:|---:|---|
| Maven unit/regression | 977 | 977 | 0 | 131 XML Surefire; `be/target/patient-qa-unit.log` |
| DB integration: lọc tài liệu dùng cho RAG | 2 | 2 | 0 | `EmbeddingStoreStatusFilterIT`; PostgreSQL thật |
| Frontend Node tests | 12 | 12 | 0 | `be/target/patient-qa-frontend-tests.log` |
| API chức năng và phân quyền | 167 | 166 | 1 | [api-results.json](api-results.json) |
| API biên, đồng thời và file | 27 | 21 | 6 | [api-edge-results.json](api-edge-results.json) |
| Mở trang desktop/mobile và trang tài khoản | 38 | 38 | 0 | [ui-results.json](ui-results.json) |
| Luồng thao tác trên Chrome | 11 | 8 | 3 | [ui-functional-results.json](ui-functional-results.json) |
| WebSocket, check-in và khóa đăng nhập | 13 | 12 | 1 | [realtime-results.json](realtime-results.json) |
| PDF, kiểm tra nội dung và hình ảnh từng trang | 3 | 2 | 1 | [pdf-results.json](pdf-results.json) |

**259 ca bổ sung ở lớp API/giao diện/tài liệu: 247 đạt, 12 chưa đạt.** Nhiều ca cùng phát hiện một lỗi, nên 12 ca chưa đạt được quy về 9 vấn đề bên dưới. Không dùng tổng số ca để suy ra phần trăm bao phủ code hoặc mức độ an toàn y khoa.

Backend package và frontend production build thành công. Lint không có error, có 52 warning hiện hữu trong snapshot; build frontend cảnh báo bundle lớn hơn 500 kB. `git diff --check` không báo lỗi khoảng trắng. Snapshot của code đã kiểm thử được ghi trong [snapshot.json](snapshot.json).

## Phạm vi đã kiểm tra

| Nhóm | Đã thực thi |
|---|---|
| Tài khoản | Đăng ký, email sai, tên trống, mật khẩu yếu/UTF-8 quá dài, email trùng không phân biệt hoa thường, xác thực email một lần, đăng nhập chưa xác thực, sai mật khẩu, JWT sửa nội dung, khóa sau nhiều lần sai; đăng xuất, đổi mật khẩu, lịch sử mật khẩu, quên/reset mật khẩu, token reset dùng một lần |
| Phân quyền | Hai tài khoản độc lập; chặn đọc/sửa/xóa/xác nhận dữ liệu người khác ở các endpoint đã thử; Patient không truy cập API CMS/tài liệu quản trị; CORS origin hợp lệ và không hợp lệ |
| Hồ sơ | Tạo/sửa/tải lại, giới hạn chiều cao/cân nặng/ngày sinh, liên hệ khẩn cấp thiếu trường, version cũ, hai cập nhật đồng thời, giữ đúng số thập phân |
| Ăn uống/Bristol | CRUD, tìm kiếm, phân trang, lọc ngày Việt Nam, dữ liệu tương lai, trường bắt buộc, giới hạn độ dài, soft delete/trash/restore, truy cập chéo, HTML được hiển thị như văn bản; xu hướng/nhạy cảm/tuân thủ qua API |
| Thuốc/thông báo | Nhiều giờ uống, giờ trùng/sai/quá số lượng, khoảng ngày sai, lịch chưa bắt đầu/đã tắt, cập nhật version cũ, hai xác nhận đồng thời, thông báo đến giờ, đã đọc/chưa đọc/cài đặt; giao diện thêm/xác nhận/tắt và tải lại |
| Sàng lọc | Thiếu trường/enum sai, trường hợp nhẹ, dấu hiệu cảnh báo, lịch sử riêng theo tài khoản; wizard 5 bước, cảnh báo nhanh, check-in an toàn và gọi lặp, chặn check-in của người khác |
| Chat | Tạo phiên idempotent, SSE, lịch sử, đánh giá, retry/replay không tạo bản ghi trùng, lỗi model mô phỏng, gửi câu mới khi đang trả lời, lưu trạng thái dừng và mở lại sau refresh; hủy của tài khoản khác, sequence đến sai thứ tự |
| File chat | PNG hợp lệ, PDF có text, giả MIME, quá 5 tệp, quá 10 MB, download đúng/sai chủ sở hữu, upload vào phiên của người khác, lỗi giữa lô upload, xóa phiên, GIF từ file picker |
| RAG | Truy xuất DB thật với embedding/model mô phỏng trong luồng API; thêm 2 DB integration test xác nhận loại tài liệu ERROR/chưa duyệt/đã gỡ khỏi kết quả |
| FAQ/thư viện | Danh sách, danh mục, phân trang, slug không tồn tại, search quá 100 ký tự; mở trang trên 2 viewport |
| WebSocket | Xác thực handshake, token thiếu/sửa/thu hồi, subscription của chủ sở hữu/người khác/admin, chặn client SEND, nhận nhắc thuốc thật, giữ kết nối cũ sau logout |
| PDF | Xuất sức khỏe và chat qua API, MIME/header no-store, khoảng ngày sai, render toàn bộ 3 trang mẫu, dấu tiếng Việt, dữ liệu và bố cục |

Kiểm thử giao diện dùng Chrome headless ở 1440×1000 và 390×844. Không thấy tràn ngang toàn trang hoặc lỗi HTTP 5xx khi mở các route đã quét. Bảng thuốc có vùng cuộn riêng. Danh sách từng ca nằm trong [CASES.md](CASES.md).

## Danh sách lỗi xác nhận

### PAT-01 — S2 — WebSocket cũ vẫn nhận thông báo sau logout

- **Tái hiện:** đăng nhập lấy token A; mở `/ws/patient/websocket?access_token=A`; subscribe topic thông báo của tài khoản; gọi `POST /auth/logout` với A; từ phiên hợp lệ khác của cùng tài khoản tạo lịch thuốc và gọi `POST /patient/medications/check-due`.
- **Mong đợi:** kết nối dùng A bị đóng hoặc ngừng nhận dữ liệu khi A bị thu hồi.
- **Thực tế:** HTTP dùng A trả 401, kết nối mới dùng A bị từ chối, nhưng socket cũ vẫn mở và nhận thêm 1 thông báo thuốc: `closed=false, messagesAfterLogout=1`.
- **Ảnh hưởng:** một kết nối đã mở bằng thông tin đăng nhập cũ tiếp tục nhận dữ liệu sức khỏe sau thao tác thu hồi. Không phát hiện khả năng subscribe sang tài khoản khác trong các ca này.
- **Bằng chứng:** ca `WS logout invalidates existing connection` trong [realtime-results.json](realtime-results.json); kịch bản [realtime-suite.cjs](realtime-suite.cjs).
- **Vị trí:** [AuthService.java:283](../../../be/src/main/java/vn/gastroai/be/application/auth/AuthService.java#L283) chỉ ghi token thu hồi; [PatientWebSocketHandshakeInterceptor.java](../../../be/src/main/java/vn/gastroai/be/infrastructure/security/PatientWebSocketHandshakeInterceptor.java) kiểm tra lúc handshake; [PatientWebSocketSessionRegistry.java](../../../be/src/main/java/vn/gastroai/be/infrastructure/security/PatientWebSocketSessionRegistry.java) chỉ quản lý presence.
- **Hướng xử lý:** quản lý kết nối theo token/session và đóng khi thu hồi; bao phủ cả đổi/reset mật khẩu, khóa tài khoản và hết hạn. Các biến thể ngoài logout chưa được chứng minh trực tiếp trong đợt này.

### PAT-02 — S2 — Cân nặng 67,5 kg được báo lưu thành công nhưng thành 67 kg

- **Tái hiện:** mở hồ sơ, nhập `67.5` ở Cân nặng, bấm Cập nhật hồ sơ rồi tải lại.
- **Mong đợi:** giữ đúng giá trị hợp lệ, hoặc chặn số thập phân rõ ràng trước khi lưu nếu hợp đồng chỉ nhận số nguyên.
- **Thực tế:** form vẫn hiện `67.5` và thông báo lưu thành công; response/DB là `67`; tải lại hiển thị `67`.
- **Ảnh hưởng:** dữ liệu sức khỏe bị thay đổi âm thầm; giá trị đang nhìn thấy sau lưu khác giá trị được lưu.
- **Bằng chứng:** API và UI cùng xác nhận; [ảnh sau tải lại](evidence/profile-decimal.png).
- **Vị trí:** [MedicalProfileRequest.java:28](../../../be/src/main/java/vn/gastroai/be/api/patient/MedicalProfileRequest.java#L28) khai báo `Integer weightKg`; [MedicalProfilePage.tsx:219](../../../fe/src/pages/patient/MedicalProfilePage.tsx#L219) cho nhập thập phân. Jackson chuyển số thực sang số nguyên trước validation.
- **Hướng xử lý:** thống nhất độ chính xác giữa UI/DTO/entity/DB/PDF và không chấp nhận chuyển kiểu gây mất dữ liệu. Chiều cao cũng dùng Integer, cần đưa vào regression khi sửa.

### PAT-03 — S3 — Bristol nhận 3,9 rồi lưu loại 3

- **Tái hiện:** `POST /patient/bristol-logs` với thời điểm quá khứ và `bristolType: 3.9`.
- **Mong đợi:** 400 vì thang phân loại chỉ có các số nguyên 1–7.
- **Thực tế:** 200, response chứa `bristolType: 3`.
- **Ảnh hưởng:** API âm thầm đổi nhóm phân loại. Radio trên UI chỉ cho chọn số nguyên nên luồng nhập thường không tạo ra giá trị này.
- **Bằng chứng:** `BRISTOL fractional type must be rejected`, [api-edge-results.json](api-edge-results.json).
- **Vị trí:** [BristolLogRequest.java:15](../../../be/src/main/java/vn/gastroai/be/api/patient/BristolLogRequest.java#L15); cần kiểm soát coercion JSON trước khi áp dụng Min/Max.

### PAT-04 — S3 — Search FAQ/bài viết quá dài trả lỗi hệ thống 500

- **Tái hiện:** gọi `/faqs?q=` hoặc `/articles?q=` với 101 ký tự `a`.
- **Mong đợi:** 400 kèm thông báo giới hạn đầu vào.
- **Thực tế:** 500, thông báo lỗi hệ thống chung; tái hiện nhiều lần. Request ID của lần chốt: FAQ `d91b4db5`, bài viết `623e6e9e`.
- **Ảnh hưởng:** phân loại sai lỗi người dùng thành lỗi server; UI hiện có giới hạn nhập nên chủ yếu ảnh hưởng client/API và giám sát lỗi.
- **Vị trí:** `@Validated`/`@Size(max=100)` ở [FaqController.java:28](../../../be/src/main/java/vn/gastroai/be/api/knowledge/FaqController.java#L28), [KnowledgeArticleController.java:27](../../../be/src/main/java/vn/gastroai/be/api/knowledge/KnowledgeArticleController.java#L27); [GlobalExceptionHandler.java:171](../../../be/src/main/java/vn/gastroai/be/api/GlobalExceptionHandler.java#L171) rơi vào handler tổng quát thay vì xử lý ConstraintViolationException.
- **Bằng chứng:** [api-results.json](api-results.json), [api-edge-results.json](api-edge-results.json).

### PAT-05 — S3 — Lỗi giữa lô upload để lại tệp không có bản ghi sử dụng

- **Tái hiện:** một request multipart gồm PNG hợp lệ trước, PNG giả sau.
- **Mong đợi:** request lỗi 400 và các tệp đã lưu trong request thất bại được dọn.
- **Thực tế:** HTTP 400 nhưng số tệp tăng `7 → 8` trong lần chốt. Tệp đầu được lưu trước khi tệp thứ hai thất bại.
- **Ảnh hưởng:** tích tụ tệp trên disk khi người dùng gửi lại; giữ tệp của thao tác thất bại ngoài vòng đời hội thoại.
- **Vị trí:** [ChatAttachmentProcessor.java:46](../../../be/src/main/java/vn/gastroai/be/application/chat/ChatAttachmentProcessor.java#L46), `process()` không dọn phần đã lưu khi vòng lặp ném lỗi trước khi trả kết quả cho controller.
- **Bằng chứng:** `UPLOAD accepted files rolled back if a later file is invalid`, [api-edge-results.json](api-edge-results.json).

### PAT-06 — S3 — Xóa phiên chat chưa xóa tệp đính kèm vật lý

- **Tái hiện:** upload PNG/PDF vào phiên; ghi nhận số tệp; DELETE phiên.
- **Mong đợi:** dọn tệp theo vòng đời xóa hội thoại, hoặc có cơ chế retention/cleanup được định nghĩa và kiểm chứng.
- **Thực tế:** DELETE trả 204, URL download trả 404, nhưng số tệp vật lý vẫn `9 → 9`. Đọc code không thấy thao tác dọn tệp trong đường xóa phiên.
- **Ảnh hưởng:** dữ liệu file còn lưu sau khi UI thông báo xóa vĩnh viễn hội thoại, đồng thời tăng sử dụng disk. Không chứng minh được truy cập file đã xóa qua API; API đã trả 404 đúng.
- **Vị trí:** [ChatHistoryService.java:269](../../../be/src/main/java/vn/gastroai/be/application/chat/ChatHistoryService.java#L269).
- **Bằng chứng:** `CHAT delete session removes saved attachments from disk`, [api-edge-results.json](api-edge-results.json).

### PAT-07 — S3 — UI cho chọn GIF nhưng gửi chat bị từ chối

- **Tái hiện:** chọn GIF 1×1 hợp lệ trong Chat, nhập câu hỏi rồi gửi.
- **Mong đợi:** giới hạn file picker/validation khớp định dạng backend hỗ trợ, hoặc backend thực sự hỗ trợ định dạng đã được UI chấp nhận.
- **Thực tế:** preview/file chip xuất hiện; gửi trả 400 vì backend chỉ nhận JPEG/PNG/WEBP/PDF/DOCX.
- **Ảnh hưởng:** thao tác đính kèm trông hợp lệ nhưng thất bại khi gửi. `.doc` và các `image/*` khác cũng có bất nhất ở code; trong đợt này chỉ GIF được tái hiện đầy đủ.
- **Vị trí:** [ChatInput.tsx:60](../../../fe/src/components/chat/ChatInput.tsx#L60), [ChatInput.tsx:120](../../../fe/src/components/chat/ChatInput.tsx#L120), [ChatAttachmentStorage.java:36](../../../be/src/main/java/vn/gastroai/be/infrastructure/filestorage/ChatAttachmentStorage.java#L36).
- **Bằng chứng:** [ui-functional-results.json](ui-functional-results.json), [ảnh gửi GIF](evidence/gif-rejected.png).

### PAT-08 — S4 — Validation form tạo unhandled Promise rejection

- **Tái hiện:** mở Thêm bữa ăn, để Món ăn trống và bấm Thêm; tương tự mở Ghi nhận Bristol, chưa chọn loại và bấm Ghi nhận.
- **Mong đợi:** hiển thị lỗi field và xử lý Promise bị reject.
- **Thực tế:** lỗi field hiển thị đúng, nhưng browser phát `pageerror: Object` ở cả hai luồng. Sau đó vẫn nhập và lưu được, chưa thấy crash màn hình.
- **Vị trí:** [FoodDiaryEntryModal.tsx:40](../../../fe/src/components/foodDiary/FoodDiaryEntryModal.tsx#L40), [BristolLogModal.tsx:35](../../../fe/src/components/bristol/BristolLogModal.tsx#L35): `validateFields().then(...)` thiếu xử lý rejection. Modal thuốc đã có catch.
- **Bằng chứng:** ca `UI no uncaught JavaScript errors`, có tên ca gây lỗi trong [ui-functional-results.json](ui-functional-results.json).

### PAT-09 — S4 — Tiêu đề mục Bristol đứng riêng cuối trang PDF

- **Tái hiện:** xuất PDF sức khỏe với bộ dữ liệu mẫu đang lưu trong [health-report.pdf](evidence/health-report.pdf).
- **Mong đợi:** tiêu đề mục đi cùng ít nhất header và dòng nội dung đầu.
- **Thực tế:** “Nhật ký Bristol” nằm cuối trang 1, toàn bộ bảng ở trang 2. Không mất nội dung.
- **Bằng chứng:** [trang 1](evidence/health-report-1.png), [trang 2](evidence/health-report-2.png).
- **Vị trí liên quan:** [HealthReportService.java:140](../../../be/src/main/java/vn/gastroai/be/application/patient/HealthReportService.java#L140), [PdfDocumentBuilder.java](../../../be/src/main/java/vn/gastroai/be/infrastructure/pdf/PdfDocumentBuilder.java).

## Tính năng gửi câu mới khi AI đang trả lời

Đã đạt trong môi trường QA: input vẫn nhập/gửi được khi stream cũ đang chạy; gửi câu thứ hai dừng câu thứ nhất; câu trả lời mới hoàn tất; lịch sử có trạng thái `sent, stopped, sent, sent`; sau refresh và chọn lại phiên vẫn hiển thị câu cũ đã dừng và câu mới. [Ảnh luồng thật qua backend](evidence/chat-interrupt.png). Test API còn bao phủ sequence cũ đến muộn, cancel của người khác, replay và lỗi model.

Model/embedding trong các ca này là HTTP stub có độ trễ điều khiển được. Kết quả xác nhận việc phối hợp UI–API–DB và hủy stream cục bộ; không chứng minh Google ngừng tính phí/tính toán ngay lập tức hoặc chất lượng câu trả lời Gemini thật.

## Điều kiện môi trường và giới hạn

- Backend QA 8091, frontend QA 5181, SMTP capture 1026, Gemini stub 8092; PostgreSQL schema `qa_patient_20261216`. Flyway đã áp dụng 90 migration PostgreSQL đến V71 trên schema trống. Không kiểm chứng restore/rollback migration trên bản sao dữ liệu production.
- MySQL `gastroai_admin` dùng cấu hình dev có sẵn, schema V23. Không thao tác quản trị; luồng Patient có thể tự ghi audit vào DB dùng chung, ví dụ check-in. Vì vậy không mô tả toàn bộ hạ tầng là cô lập tuyệt đối.
- Email chỉ vào SMTP capture local, không gửi thư ra ngoài. Chưa kiểm tra deliverability, spam, TLS của nhà cung cấp mail thật.
- Chưa chạy `RagQueryServiceIT` với Gemini thật; chưa đánh giá tính đúng đắn lâm sàng, citation grounding, prompt injection hoặc chất lượng embedding thực tế. Không suy diễn từ stub sang chất lượng AI.
- Chưa chạy integration test đăng xuất CMS bằng tài khoản admin seed; CMS được kiểm tra ở ranh giới quyền Patient, không phải toàn bộ nghiệp vụ quản trị.
- Chưa kiểm thử tải lớn/soak, nhiều backend instance, proxy/TLS/reverse proxy production, thiết bị iOS/Android thật, Safari/Firefox, screen reader hoặc audit accessibility đầy đủ.
- Chưa chạy chờ thời gian dài cho reminder định kỳ, triage timer/failsafe/escalation hoặc dọn thùng rác đến hạn; các scheduler này tắt hoặc kéo dài ở QA. Check-due và check-in được gọi trực tiếp qua API thật.
- Bộ PDF đã xem có 3 trang; chưa kiểm chứng báo cáo hàng trăm trang, tài liệu scan/OCR hoặc mọi kiểu file Word.

Các mục trên là **chưa thực hiện/ngoài điều kiện kiểm thử**, không được tính là PASS. Với các ca đã chạy, không phát hiện truy cập chéo dữ liệu hai bệnh nhân; đây không phải chứng nhận pentest toàn diện.

## Chất lượng bộ kiểm thử và bàn giao

Các lỗi của kịch bản đã được đối chiếu với contract và sửa trước khi chốt: tên field `sessions/status`, title chat đã format, tên truy cập của nút có icon, chờ React redirect, mã trả về theo API thực tế, endpoint lịch sử triage không có tham số size. Lần chạy sau khóa đăng nhập làm token B vô hiệu đúng thiết kế; đã reset riêng tài khoản QA B, đăng nhập lại và chạy lại các ca ownership. Ca cập nhật đồng thời dùng giá trị mới duy nhất để tránh trường hợp một request không thay đổi dữ liệu và không tăng version. Các hiện tượng này không bị ghi thành lỗi sản phẩm.

`*-initial-results.json` giữ kết quả thăm dò, không cộng vào bảng tổng. Chỉ các file được liệt kê trong bảng kết quả là nguồn chốt. Các ca mutation dùng cùng bộ tài khoản phải chạy tuần tự; suite realtime/lockout chạy cuối.

Đợt QA này chỉ thêm kế hoạch, kịch bản và báo cáo; không sửa code nghiệp vụ. Theo yêu cầu tiếp theo của người dùng, toàn bộ workspace đã được chuyển sang `fix/patient-chat-interruption`; đối chiếu SHA-256 của 127 file trước/sau chuyển cho thấy không thay đổi nội dung, con trỏ `dev` giữ nguyên `84bec22`. Code chat và bộ QA được lưu thành commit cục bộ trên nhánh mới; chưa push/merge vào dev. Tài liệu Word và thư mục tmp có sẵn nằm ngoài các commit này.

Tài khoản/token/password/raw mail nằm trong `be/target/patient-qa/` được Git ignore, không đưa vào báo cáo. Dữ liệu QA được giữ để tái hiện. Hướng dẫn chạy: [RUN.md](RUN.md).

Đã dừng ba process QA (backend, frontend, SMTP/model stub) sau khi thực thi; dịch vụ người dùng ở 8080/5173 vẫn hoạt động.

Ưu tiên sửa PAT-01 và PAT-02, sau đó xử lý validation và vòng đời file. Khi sửa xong, chạy lại đúng ca lỗi và regression liên quan; cần thêm lượt Gemini thật và môi trường triển khai trước khi nghiệm thu phát hành.
