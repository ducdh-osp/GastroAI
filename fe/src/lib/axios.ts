import axios from 'axios'
import { API_BASE_URL } from './apiBaseUrl'

const baseURL = API_BASE_URL

export const apiClient = axios.create({
  baseURL,
  // 100s (không phải 10s mặc định): /chat/messages gọi Gemini tuần tự 2-3 lượt
  // (embedding câu hỏi + sinh câu trả lời + sinh câu hỏi gợi ý), cộng dồn dễ vượt 10s.
  // Cũng phải đủ dài để chịu được cold-start của Render free-tier (tới ~90s khi server
  // đang ngủ) — timeout ngắn hơn sẽ tự hủy request trước khi server kịp tỉnh và trả lời.
  timeout: 100000,
})

/** Đọc JWT hiện tại từ localStorage — dùng chung cho interceptor axios và fetch streaming. */
export function getAuthToken(): string | null {
  try {
    const raw = localStorage.getItem('gastroai.auth')
    if (!raw) return null
    const { token } = JSON.parse(raw) as { token?: string }
    return token ?? null
  } catch {
    return null
  }
}

// Tự động gắn Authorization header từ token đang lưu trong localStorage
apiClient.interceptors.request.use((config) => {
  const token = getAuthToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})