import { useEffect, useRef, useState } from 'react'
import { revealEnd } from '../lib/typewriter'

/** Tốc độ hiện câu trả lời - tăng để chữ chạy nhanh hơn, giảm để chậm hơn. */
const CHARS_PER_SECOND = 80
const TICK_MS = 40

/**
 * Hiện dần `content` theo từng từ, không phụ thuộc server gửi về nhanh hay chậm.
 * `enabled = false` thì trả nguyên văn ngay.
 */
export function useTypewriter(content: string, enabled: boolean): { text: string; isTyping: boolean } {
  const [revealed, setRevealed] = useState(0)
  // Đọc qua ref để token mới về liên tục không khởi động lại bộ đếm giờ.
  const contentRef = useRef(content)
  const revealedRef = useRef(0)
  const isTyping = enabled && revealed < content.length

  useEffect(() => {
    contentRef.current = content
  }, [content])

  useEffect(() => {
    if (!isTyping) return
    const startAt = revealedRef.current
    const startTime = performance.now()
    // Tính theo thời gian thực: tab chạy nền bị trình duyệt bóp timer vẫn đuổi kịp.
    const timer = window.setInterval(() => {
      const target = startAt + Math.floor(((performance.now() - startTime) / 1000) * CHARS_PER_SECOND)
      if (target <= startAt) return
      const next = revealEnd(contentRef.current, target)
      if (next <= revealedRef.current) return
      revealedRef.current = next
      setRevealed(next)
    }, TICK_MS)
    return () => window.clearInterval(timer)
  }, [isTyping])

  return { text: isTyping ? content.slice(0, revealed) : content, isTyping }
}
