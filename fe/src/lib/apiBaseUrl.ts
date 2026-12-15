// Không có VITE_API_BASE_URL thì coi BE chạy cùng máy với trang FE (cổng 8080): mở FE bằng IP LAN
// sẽ gọi BE ở chính IP đó, thay vì localhost của máy người xem.
export const API_BASE_URL: string =
  import.meta.env.VITE_API_BASE_URL || `${window.location.protocol}//${window.location.hostname}:8080/api/v1`

export const API_ORIGIN: string = new URL(API_BASE_URL, window.location.href).origin
