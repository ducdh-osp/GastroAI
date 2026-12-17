# Xác nhận nhánh sau khi đồng bộ dev — 17/12/2026

Theo yêu cầu chuyển code local sang nhánh khác, đã tạo `fix/patient-chat-interruption`, lưu code và QA thành commit, rồi fetch `origin/dev`. Remote đã có thêm 4 commit, đầu nhánh là `2b9e17b`; đã rebase nhánh làm việc lên commit này.

`dev` local vẫn ở `84bec227fe81df0d2819c97747a6e9a0c5619101`. Nhánh `backup/patient-chat-before-dev-sync` giữ nguyên 2 commit trước rebase. Không push hoặc merge vào dev. Tài liệu Word và `tmp` có sẵn không nằm trong commit.

## Điều chỉnh để tích hợp

- Upstream dùng `V71__triage_benchmark_cases.sql` và V72 seed benchmark. Migration chat local được đổi tên từ `V71__interruptible_chat.sql` thành `V73__interruptible_chat.sql`, giữ nguyên câu lệnh SQL.
- Giữ thay đổi upstream tại ChatContainer (`App.useApp()` cho message) và thông báo tiếng Việt của ChatHistoryService; tính năng ngắt câu trả lời vẫn được giữ.
- Build incremental còn giữ bản resource V71 cũ trong `target/classes`, gây lỗi duplicate version ở lần khởi động thử đầu. Đã xóa đúng resource build cũ, đóng gói lại và kiểm tra danh sách migration bên trong JAR: 92 version PostgreSQL, không trùng, có chat V73. Đây là artifact build cũ, không phải lỗi còn tồn tại trong source.

## Xác minh sau đồng bộ

| Kiểm tra | Kết quả |
|---|---|
| Maven package và unit/regression | 998 tests, 0 failure/error/skip |
| Frontend production build | Đạt |
| Frontend lint | Exit 0, vẫn có warning |
| Frontend Node tests | 12/12 đạt |
| Migration trong JAR | 92 PostgreSQL migration, không trùng version |
| Khởi động với schema mới `qa_patient_20261217_sync` | Áp dụng đủ 92 migration đến V73, server khởi động thành công |
| Kiểm tra API/UI sau đồng bộ | 12/12 đạt trong [post-sync-smoke-results.json](post-sync-smoke-results.json) |

Các ca sau đồng bộ gồm đăng ký/xác thực email local/đăng nhập, mở API hồ sơ/thông báo/bài viết/FAQ, bootstrap phiên idempotent, SSE và lưu lịch sử, UI gửi câu mới dừng câu cũ và tải lại lịch sử, kiểm tra lỗi JavaScript và thu hồi JWT qua logout. Model vẫn là stub local.

Báo cáo [REPORT.md](REPORT.md) và 259 ca của lượt QA đầy đủ mô tả snapshot trước đồng bộ. Không khẳng định đã chạy lại toàn bộ 259 ca trên upstream mới, hoặc 9 vấn đề đã được sửa. Chỉ phạm vi trong bảng này được chạy lại sau rebase.

## Database local đã áp dụng V71 cũ

Đọc metadata xác nhận `public.flyway_schema_history` của DB local có bản ghi thành công `version=71`, `script=V71__interruptible_chat.sql`. Backend người dùng tại 8080 vẫn đang chạy với trạng thái đó.

Code mới có V71 của upstream và V73 cho chat. Vì vậy **không khởi động lại code mới trên schema public này trước khi đối chiếu và đồng bộ lịch sử Flyway**: validation sẽ thấy V71 không khớp, và không được chạy lặp SQL chat vì cột/index đã tồn tại. Không dùng repair tự động để nhận checksum mới cho V71 mà bỏ qua SQL benchmark.

Không sửa/xóa dữ liệu hoặc metadata của schema public trong tác vụ chuyển nhánh. Cần sao lưu và đối chiếu bản migration chat đã áp dụng với V73, điều chỉnh lịch sử theo migration thực sự đã chạy, sau đó áp dụng V71/V72 upstream bằng công cụ Flyway có kiểm soát. Đây là bước chuyển đổi riêng cho DB local đã chạy bản chưa merge; database dev của nhóm chưa áp dụng V71 chat không cần chuyển đổi này.

Để kiểm thử ngay, dùng schema QA mới đã xác nhận ở trên. Không tái sử dụng schema QA cũ `qa_patient_20261216` với JAR mới vì schema đó cũng lưu tên V71 chat cũ. Đã dừng các process QA sau khi hoàn tất, dịch vụ 8080/5173 vẫn hoạt động; dữ liệu QA giữ lại để tái hiện.
