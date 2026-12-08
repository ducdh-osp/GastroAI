# fe — Frontend GastroAI

Vite + React 19 + TypeScript + Tailwind CSS v4 + Ant Design 6. Cấu trúc tham khảo dự án CSDL-CC (FPT/OSP) — bỏ `graphql/` (BE dùng REST) và `i18n/` (chỉ tiếng Việt, ngoài scope đề cương).

## Package nghĩa là gì

```
src/
├── api/               Hàm gọi API backend qua axios, 1 file/feature (hiện có auth.ts).
├── components/<feature>/   Component UI riêng từng phân hệ. Hiện rỗng — điền khi code UI thật.
├── components/layout/, components/brand/   Component dùng chung (header, logo...). Chưa dùng.
├── hooks/             Custom React hook dùng chung nhiều nơi. Chưa dùng.
├── layouts/           Khung trang tổng (sidebar, header) bọc quanh pages. Chưa dùng.
├── lib/               Tiện ích kỹ thuật thuần, không phải business (vd lib/axios.ts — axios instance).
├── pages/<feature>/   Component trang hoàn chỉnh ứng với 1 route (vd pages/auth/LoginPage.tsx).
├── routes/            Khai báo router (router.tsx) + route guard (ProtectedRoute.tsx).
├── stores/            State dùng chung toàn app, hiện dùng React Context (không thêm thư viện state
│                      ngoài vì chưa cần) — authStore.tsx giữ JWT + thông tin người dùng đang đăng nhập.
├── styles/            CSS dùng chung ngoài phạm vi 1 component. Chưa dùng.
└── test/              Test setup. Chưa dùng.
```

## Luồng hoạt động — ví dụ UC0002 (Đăng nhập)

1. User vào `/login` → `routes/router.tsx` render `pages/auth/LoginPage.tsx`.
2. Submit form (Ant Design `Form`) → gọi `useAuth().login()` từ `stores/authStore.tsx`.
3. `authStore` gọi `api/auth.ts` → `login()` → `apiClient.post('/auth/login', ...)` (axios instance khai ở `lib/axios.ts`, baseURL đọc từ biến môi trường `VITE_API_BASE_URL`).
4. Nhận `AuthResponse` (token, email, fullName) → lưu vào `localStorage` + state của `AuthProvider`.
5. `LoginPage` gọi `navigate('/')` → `routes/ProtectedRoute.tsx` thấy `isAuthenticated=true` → render `pages/patient/HomePage.tsx`.
6. BE trả lỗi (401 sai mật khẩu) → `LoginPage` bắt lỗi trong `catch`, hiển thị `Alert` đỏ, không điều hướng.

## Chạy local

```bash
cp .env.example .env   # thường không cần sửa: để trống VITE_API_BASE_URL thì FE gọi BE ở cùng máy với trang, cổng 8080
npm run dev            # Vite in thêm dòng "Network: http://192.168.x.x:5173" cho máy khác trong LAN
```

### Thử từ máy khác trong mạng LAN (cảnh báo Triage, thông báo qua WebSocket)

Ví dụ máy A chạy cả BE và FE, IP là `192.168.1.10` (Windows: `ipconfig`, dòng IPv4 Address).

1. **BE trên máy A**: thêm origin LAN vào `CORS_ALLOWED_ORIGIN` (nhiều giá trị cách nhau dấu phẩy, được dùng `*`),
   rồi khởi động lại BE:
   `CORS_ALLOWED_ORIGIN=http://localhost:5173,http://192.168.1.10:5173`
   (hoặc `http://localhost:5173,http://192.168.1.*:5173` cho cả dải mạng). Không được đặt `*` một mình.
2. **`fe/.env` trên máy A**: xoá hoặc để trống dòng `VITE_API_BASE_URL`. File `.env` chép từ bản `.env.example` cũ có
   `VITE_API_BASE_URL=http://localhost:8080/api/v1`, chính dòng này làm máy B gọi nhầm `localhost` của máy B.
   Sửa `.env` xong phải tắt `npm run dev` rồi chạy lại.
3. **Tường lửa máy A**: cho phép cổng `5173` và `8080` (lần đầu Windows hỏi thì bấm Allow cho mạng Private).
4. **Máy B** mở `http://192.168.1.10:5173`.

Nên để FE và BE trên **cùng một máy** và mở bằng **cùng một tên máy/IP**. Nếu trang mở ở `localhost` mà API ở
`192.168.1.10` (hoặc FE, BE ở hai máy khác nhau), trình duyệt coi là khác site nên không gửi cookie đăng nhập CMS,
CMS sẽ bị đẩy về trang đăng nhập liên tục.
