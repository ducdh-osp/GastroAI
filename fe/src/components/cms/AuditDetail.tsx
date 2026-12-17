import { ArrowRightOutlined } from '@ant-design/icons'
import { Tag, Tooltip, Typography } from 'antd'
import { Fragment, type ReactNode } from 'react'
import { parseAuditDetail } from '../../lib/auditDetail'

const { Text } = Typography

// Trong 1 câu: kết quả "postgresOk=true" (vd trong ngoặc của cảnh báo khôi phục) và tên file sao lưu.
// Email, URL, tên tài liệu hiện chữ thường: đóng khung làm chữ nhỏ và cắt đôi URL có đuôi .pdf.
const INLINE_TOKEN = /(\b(?:postgresOk|mysqlOk)=(?:true|false)\b|\b(?:postgres|mysql)_\d{8}_\d{6}\.sql\b)/g
const DB_NAME: Record<string, string> = { postgresOk: 'PostgreSQL', mysqlOk: 'MySQL' }
// Mã enum kiểu DOCUMENT_UPLOAD (có dấu gạch dưới) - log "Xuất nhật ký" cũ ghi mã thay vì nhãn.
const ENUM_CODE = /đối tượng ([A-Z][A-Z_]+)\b|\b([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+)\b/g

/** Nhãn tiếng Việt cho mã hành động / loại đối tượng xuất hiện trong chuỗi chi tiết. */
export interface AuditCodeLabels {
  actions: Record<string, string>
  targets: Record<string, string>
  /** Vai trò CMS (ADMIN, CONTENT_AUTHOR...) - vd "Vai trò mới: CONTENT_AUTHOR". */
  roles?: Record<string, string>
}

// Mã vai trò đứng riêng (ADMIN, OPERATIONS không có dấu gạch dưới nên ENUM_CODE không bắt).
const ROLE_CODE = /\b[A-Z][A-Z_]*[A-Z]\b/g

function replaceCodes(text: string, labels?: AuditCodeLabels): string {
  if (!labels) return text
  return text.replace(ENUM_CODE, (match, target?: string, action?: string) => {
    if (target) return labels.targets[target] ? `đối tượng «${labels.targets[target]}»` : match
    if (action) return labels.actions[action] ? `«${labels.actions[action]}»` : match
    return match
  }).replace(ROLE_CODE, (code) => labels.roles?.[code] ?? code)
}

function resultTag(ok: boolean, prefix = ''): ReactNode {
  return ok
    ? <Tag color="success" className="!m-0">{prefix}Thành công</Tag>
    : <Tag color="error" className="!m-0">{prefix}Thất bại</Tag>
}

function renderTokens(rawText: string, labels?: AuditCodeLabels): ReactNode {
  const text = replaceCodes(rawText, labels)
  // split với nhóm bắt: phần tử lẻ là token cần làm nổi bật.
  return text.split(INLINE_TOKEN).map((piece, index) => {
    if (index % 2 === 0) return <Fragment key={index}>{piece}</Fragment>
    const result = /^(postgresOk|mysqlOk)=(true|false)$/.exec(piece)
    if (result) return <Fragment key={index}>{resultTag(result[2] === 'true', `${DB_NAME[result[1]]}: `)}</Fragment>
    return <span key={index} className="font-medium">{piece}</span>
  })
}

function renderValue(label: string | null, value: string, labels?: AuditCodeLabels): ReactNode {
  if ((label === 'PostgreSQL' || label === 'MySQL') && (value === 'true' || value === 'false')) {
    return resultTag(value === 'true')
  }
  const arrow = value.split(/\s+→\s+/)
  if (arrow.length === 2) {
    // Có nhãn ("Tên: «A» → «B»", "Thứ tự: 1 → 2") = giá trị cũ → mới: giá trị cũ chữ mờ, giá trị mới in đậm.
    // Không nhãn ("không phản hồi sau 3 phút → Cần can thiệp") = diễn biến: giữ nguyên chữ, chỉ thêm mũi tên.
    // Để inline (không inline-flex): khối flex không bị line-clamp cắt nên tên/URL dài sẽ kéo cao dòng trong bảng.
    return (
      <span>
        {label ? <Text type="secondary">{renderTokens(arrow[0], labels)}</Text> : <span>{renderTokens(arrow[0], labels)}</span>}
        <ArrowRightOutlined className="mx-1 text-[10px] text-slate-400" />
        {label ? <Text strong>{renderTokens(arrow[1], labels)}</Text> : <span>{renderTokens(arrow[1], labels)}</span>}
      </span>
    )
  }
  return renderTokens(value, labels)
}

/**
 * Cột "Chi tiết" của nhật ký hoạt động, tách từng ý bằng parseAuditDetail.
 * compact = ô trong bảng (1-2 dòng, rê chuột xem nguyên văn); không compact = ngăn kéo chi tiết.
 */
export function AuditDetail({ detail, compact = false, labels }: {
  detail: string | null
  compact?: boolean
  labels?: AuditCodeLabels
}) {
  if (!detail) return <Text type="secondary">—</Text>
  const parts = parseAuditDetail(detail)

  if (compact) {
    return (
      <Tooltip title={<div className="whitespace-pre-wrap">{detail}</div>} placement="topLeft">
        <div className="line-clamp-2 text-sm leading-6 [overflow-wrap:anywhere]">
          {parts.map((part, index) => (
            <span key={index} className="mr-3 inline">
              {part.label && <Text type="secondary" className="text-xs">{part.label}: </Text>}
              {renderValue(part.label, part.value, labels)}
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
          <dd className="m-0 leading-6 [overflow-wrap:anywhere]">{renderValue(part.label, part.value, labels)}</dd>
        </Fragment>
      ) : (
        // Ý không có nhãn (câu mô tả) chiếm cả hàng.
        <dd key={index} className="col-span-2 m-0 leading-6 [overflow-wrap:anywhere]">{renderValue(null, part.value, labels)}</dd>
      ))}
    </dl>
  )
}
