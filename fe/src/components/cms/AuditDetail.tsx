import { ArrowRightOutlined } from '@ant-design/icons'
import { Tag, Tooltip, Typography } from 'antd'
import { Fragment, type ReactNode } from 'react'

const { Text } = Typography

/**
 * Cột "Chi tiết" của nhật ký là 1 chuỗi BE ghép sẵn, vd:
 *   "email=admin02@gastroai.vn; lý do: sai email hoặc mật khẩu"
 *   "Đã sao lưu postgres_20261217_020000.sql và mysql_20261217_020000.sql"
 *   "postgresOk=true, mysqlOk=false"
 *   "Vai trò mới: CONTENT_EDITOR · Tạo tài khoản mới"
 * Tách thành từng ý (nhãn - giá trị) để đọc nhanh. Chỉ đổi cách HIỂN THỊ, dữ liệu gốc giữ nguyên
 * (xuất file vẫn là chuỗi gốc). Chuỗi không đúng mẫu thì hiện nguyên văn như cũ.
 */

interface DetailPart {
  label: string | null
  value: string
}

// Ngăn cách giữa các ý: "; " , " · " , " | " , hoặc ", " khi ngay sau là "khoá=".
const PART_SEPARATOR = /\s*;\s+|\s+·\s+|\s+\|\s+|,\s+(?=[A-Za-z]\w*=)/
// "khoá=giá trị" hoặc "Nhãn: giá trị" (nhãn ngắn, không chứa = hay :).
const LABELLED_PART = /^([^=:]{1,30}?)\s*(?:=|:\s)\s*(.+)$/
// Email và tên file đáng chú ý -> hiện kiểu mã cho dễ nhận ra.
const CODE_TOKEN = /([\w.+-]+@[\w-]+(?:\.[\w-]+)+|[\w.-]+\.(?:sql|pdf|docx|csv|xlsx))/g

const LABEL_TEXT: Record<string, string> = {
  email: 'Email',
  'lý do': 'Lý do',
  postgresOk: 'PostgreSQL',
  mysqlOk: 'MySQL',
  id: 'Mã',
}

export function parseAuditDetail(detail: string): DetailPart[] {
  return detail
    .split(PART_SEPARATOR)
    .map((part) => part.trim())
    .filter((part) => part.length > 0)
    .map((part) => {
      const match = LABELLED_PART.exec(part)
      if (!match) return { label: null, value: part }
      const rawLabel = match[1].trim()
      return { label: LABEL_TEXT[rawLabel] ?? rawLabel, value: match[2].trim() }
    })
}

function renderTokens(text: string): ReactNode {
  return text.split(CODE_TOKEN).map((piece, index) =>
    // split với nhóm bắt: phần tử lẻ là email/tên file.
    index % 2 === 1
      ? <Text key={index} code className="!text-xs">{piece}</Text>
      : <Fragment key={index}>{piece}</Fragment>,
  )
}

function renderValue(label: string | null, value: string): ReactNode {
  // Kết quả sao lưu: "true"/"false" -> nhãn màu dễ đọc.
  if ((label === 'PostgreSQL' || label === 'MySQL') && (value === 'true' || value === 'false')) {
    return value === 'true'
      ? <Tag color="success" className="!m-0">Thành công</Tag>
      : <Tag color="error" className="!m-0">Thất bại</Tag>
  }
  // "giá trị cũ → giá trị mới"
  const arrow = value.split(/\s+→\s+/)
  if (arrow.length === 2) {
    return (
      <span className="inline-flex flex-wrap items-center gap-1">
        <Text delete type="secondary">{renderTokens(arrow[0])}</Text>
        <ArrowRightOutlined className="text-[10px] text-slate-400" />
        <Text strong>{renderTokens(arrow[1])}</Text>
      </span>
    )
  }
  return renderTokens(value)
}

/**
 * compact = ô trong bảng: các ý nối trên 1-2 dòng, rê chuột xem đủ.
 * Không compact = ngăn kéo "Chi tiết hoạt động": mỗi ý 1 dòng, nhãn bên trái.
 */
export function AuditDetail({ detail, compact = false }: { detail: string | null; compact?: boolean }) {
  if (!detail) return <Text type="secondary">—</Text>
  const parts = parseAuditDetail(detail)

  if (compact) {
    return (
      <Tooltip title={<div className="whitespace-pre-wrap">{detail}</div>} placement="topLeft">
        <div className="line-clamp-2 text-sm leading-6">
          {parts.map((part, index) => (
            <span key={index} className="mr-3 inline">
              {part.label && <Text type="secondary" className="text-xs">{part.label}: </Text>}
              {renderValue(part.label, part.value)}
            </span>
          ))}
        </div>
      </Tooltip>
    )
  }

  return (
    <dl className="m-0 grid grid-cols-[minmax(0,auto)_1fr] gap-x-4 gap-y-1.5">
      {parts.map((part, index) => part.label ? (
        <Fragment key={index}>
          <dt className="text-xs leading-6 text-slate-500 dark:text-white/60">{part.label}</dt>
          <dd className="m-0 break-words leading-6">{renderValue(part.label, part.value)}</dd>
        </Fragment>
      ) : (
        // Ý không có nhãn (câu mô tả) chiếm cả hàng.
        <dd key={index} className="col-span-2 m-0 break-words leading-6">{renderValue(null, part.value)}</dd>
      ))}
    </dl>
  )
}

/** Tác vụ nền của máy chủ (sao lưu tự động...) không có request nên BE ghi IP = "unknown". */
export function isServerTask(log: { actorType: string; ipAddress: string | null }): boolean {
  return log.actorType === 'SYSTEM' && (!log.ipAddress || log.ipAddress === 'unknown')
}

/** "0:0:0:0:0:0:0:1" (Java ghi IPv6 loopback dạng đầy đủ) -> "::1" cho gọn. */
export function formatIp(ip: string): string {
  return ip === '0:0:0:0:0:0:0:1' ? '::1' : ip
}
