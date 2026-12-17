/**
 * Tách chuỗi "Chi tiết" của nhật ký hoạt động (BE ghép sẵn) thành từng ý nhãn - giá trị để hiển thị.
 * Chỉ đổi cách HIỂN THỊ: dữ liệu gốc và file xuất vẫn là chuỗi nguyên văn.
 *
 * Mẫu thật trong BE:
 *   "email=admin02@gastroai.vn; lý do: sai email hoặc mật khẩu"
 *   "postgresOk=true, mysqlOk=false, chạy bằng lệnh trên máy chủ; PostgreSQL: <lỗi>"
 *   "Dữ liệu hệ thống vừa được khôi phục (postgresOk=true, mysqlOk=true, ...)"   (ngoặc: không tách bên trong)
 *   "Tạo bài «Trào ngược dạ dày thực quản: hiểu đúng…» · đăng ngay"               (« »: không tách bên trong)
 *   "Bệnh nhân #12 · không phản hồi sau 3 phút → Cần can thiệp"                  (mũi tên trong câu mô tả)
 *   "Tên: «A» → «B»"                                                              (mũi tên = giá trị cũ → mới)
 */

export interface AuditDetailPart {
  label: string | null
  value: string
}

const OPENERS = '(«“['
const CLOSERS = ')»”]'
const LABEL_TEXT: Record<string, string> = {
  email: 'Email',
  'lý do': 'Lý do',
  postgresOk: 'PostgreSQL',
  mysqlOk: 'MySQL',
  id: 'Mã',
}
const MAX_LABEL_LENGTH = 30

/**
 * Độ sâu ngoặc tại từng vị trí: chỉ tách / nhận nhãn ở độ sâu 0 (ngoài ngoặc và ngoài «»).
 * Chỉ tính các cặp ngoặc có mở có đóng: ngoặc lẻ (vd mặt cười ":(" trong ghi chú) bị bỏ qua,
 * nếu không thì cả phần phía sau bị coi là "trong ngoặc" và không được tách ý.
 */
function depthAt(text: string): number[] {
  const matched = new Set<number>()
  const stack: number[] = []
  for (let i = 0; i < text.length; i++) {
    const open = OPENERS.indexOf(text[i])
    const close = CLOSERS.indexOf(text[i])
    if (open >= 0) stack.push(i)
    else if (close >= 0) {
      // Tìm ngoặc mở cùng loại gần nhất; các ngoặc mở lẻ nằm trên nó bị bỏ.
      for (let k = stack.length - 1; k >= 0; k--) {
        if (OPENERS.indexOf(text[stack[k]]) === close) {
          matched.add(stack[k]).add(i)
          stack.length = k
          break
        }
      }
    }
  }
  const depths: number[] = []
  let depth = 0
  for (let i = 0; i < text.length; i++) {
    if (matched.has(i) && OPENERS.includes(text[i])) depth++
    depths.push(depth)
    if (matched.has(i) && CLOSERS.includes(text[i])) depth--
  }
  return depths
}

// Ngăn cách ý: "; " , " · " , " | " , hoặc ", " (chỉ khi ngay trước là "=true/false" hay ngay sau là "khoá=").
const SEPARATOR = /^(?:;\s+|\s+·\s+|\s+\|\s+|,\s+)/

/** Tách các ý, bỏ qua dấu ngăn cách nằm trong ngoặc ( ) hoặc « ». */
function splitTopLevel(detail: string): string[] {
  const depths = depthAt(detail)
  const parts: string[] = []
  let start = 0
  let i = 0
  while (i < detail.length) {
    const separator = depths[i] === 0 ? SEPARATOR.exec(detail.slice(i))?.[0] : undefined
    const isComma = separator?.startsWith(',')
    const accepted = separator !== undefined && (!isComma
      || /=(?:true|false)$/.test(detail.slice(start, i))
      || /^[A-Za-z]\w*=/.test(detail.slice(i + separator.length)))
    if (accepted) {
      parts.push(detail.slice(start, i))
      i += separator.length
      start = i
    } else {
      i++
    }
  }
  parts.push(detail.slice(start))
  return parts.map((part) => part.trim()).filter((part) => part.length > 0)
}

/** "khoá=giá trị" hoặc "Nhãn: giá trị": dấu = / ": " phải nằm ngoài ngoặc, nhãn tối đa 30 ký tự. */
function splitLabel(part: string): AuditDetailPart {
  const depths = depthAt(part)
  for (let i = 1; i < part.length && i <= MAX_LABEL_LENGTH; i++) {
    if (depths[i] !== 0) break
    const isEquals = part[i] === '='
    const isColon = part[i] === ':' && part[i + 1] === ' '
    if (!isEquals && !isColon) continue
    const rawLabel = part.slice(0, i).trim()
    const value = part.slice(i + 1).trim()
    if (!rawLabel || !value) break
    // "; PostgreSQL: <lỗi>" (lỗi khôi phục/sao lưu) khác với "postgresOk=true" (kết quả).
    const label = rawLabel === 'PostgreSQL' || rawLabel === 'MySQL' ? `Lỗi ${rawLabel}` : rawLabel
    return { label: LABEL_TEXT[label] ?? label, value }
  }
  return { label: null, value: part }
}

export function parseAuditDetail(detail: string): AuditDetailPart[] {
  return splitTopLevel(detail).map(splitLabel)
}

/** Tác vụ nền của máy chủ (sao lưu tự động...) không có request nên BE ghi IP = "unknown". */
export function isServerTask(log: { actorType: string; ipAddress: string | null }): boolean {
  return log.actorType === 'SYSTEM' && (!log.ipAddress || log.ipAddress === 'unknown')
}

/** "0:0:0:0:0:0:0:1" (Java ghi IPv6 loopback dạng đầy đủ) -> "::1" cho gọn. */
export function formatIp(ip: string): string {
  return ip === '0:0:0:0:0:0:0:1' ? '::1' : ip
}
