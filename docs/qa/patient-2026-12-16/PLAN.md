# Kế hoạch kiểm thử phân hệ Patient — 16/12/2026

## Bản kiểm thử và phạm vi
- Git: dev, commit gốc 84bec22; bao gồm thay đổi local tính năng ngắt câu trả lời chat. Không có nhánh Git tên Patient.
- Kiểm thử UC tài khoản, hồ sơ, ăn uống, Bristol, xu hướng/nhạy cảm/tuân thủ, thuốc, thông báo, triage, chat/RAG, FAQ/thư viện, PDF.
- Căn cứ: 00-General/01-XacThuc-TaiKhoan, 02-NguoiDung-BenhNhan, 03-AIChatbot-RAG, 05-ThongBao-Notification; đối chiếu API/route hiện tại vì tài liệu có mục cũ.
- CMS chỉ kiểm tra ranh giới phân quyền và dữ liệu nội dung dùng bởi Patient.

## Môi trường và dữ liệu
- Giữ nguyên code nghiệp vụ trong đợt kiểm thử; lỗi được ghi thành defect với bằng chứng.
- Backend kiểm thử riêng cổng 8091; frontend riêng cổng 5181. Không dừng các dịch vụ người dùng tại 8080/5173.
- PostgreSQL schema riêng qa_patient_20261216; các tài khoản/dữ liệu đều giả lập QA. MySQL dùng cấu hình dev hiện có, không thực hiện thao tác quản trị.
- Email dùng SMTP capture local, không gửi thư ra ngoài. Gemini dùng HTTP stub để kiểm thử hợp đồng, lỗi, race, cancellation; chất lượng sinh nội dung thực tế phải ghi riêng là chưa xác nhận.

## Các lớp kiểm thử
1. Baseline: compile/build, lint, unit/regression suites, thống kê độ phủ theo chức năng (không đồng nhất số test với coverage).
2. API thật + DB: happy path, null/rỗng/giới hạn, thời gian VN, phân trang/sort, CRUD, trash/restore, optimistic locking, ownership với hai tài khoản, xác thực/hết hạn/logout.
3. Luồng liên chức năng: ghi nhật ký → xu hướng/tuân thủ/nhạy cảm; lịch thuốc → thông báo → xác nhận; assessment/chat → triage/check-in; lịch sử → xuất PDF.
4. Giao diện thật: desktop/mobile, điều hướng, form validation, lưu/tải lại, trạng thái lỗi/loading/empty, phiên hết hạn, XSS, thao tác nhanh.
5. Chat: gửi nhiều câu, hủy trước token/giữa stream/hậu xử lý, retry, đổi phiên, file hợp lệ/sai/quá dung lượng, request đến sai thứ tự.
6. Đối chiếu kết quả và lập báo cáo severity, bước tái hiện, expected/actual, evidence, phạm vi chưa kiểm tra.

## Mức lỗi và kết luận
- S1: lộ/sửa dữ liệu khác tài khoản, mất dữ liệu nghiêm trọng, luồng cấp thiết sai nguy hiểm.
- S2: chức năng chính không dùng được hoặc dữ liệu sai có thể tái hiện.
- S3: chức năng phụ, validation/UX lỗi có cách xử lý vòng.
- S4: hiển thị/tài liệu nhỏ.
- Mỗi case ghi PASS/FAIL/BLOCKED, không tính review tĩnh là test end-to-end.
