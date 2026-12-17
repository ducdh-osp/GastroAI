import { cmsApiClient } from '../lib/cmsAxios'
import { extractErrorMessage } from '../lib/errors'

export type AuditAction =
  | 'DOCUMENT_UPLOAD'
  | 'DOCUMENT_REPLACE'
  | 'DOCUMENT_NEW_VERSION'
  | 'DOCUMENT_ACTIVATE_VERSION'
  | 'DOCUMENT_APPROVE_CONTENT'
  | 'DOCUMENT_UPDATE_INFO'
  | 'DOCUMENT_PUBLISH'
  | 'DOCUMENT_UNPUBLISH'
  | 'DOCUMENT_DELETE_VERSION'
  | 'DOCUMENT_DELETE'
  | 'DOCUMENT_RETRY'
  | 'RBAC_ROLE_CHANGE'
  | 'PATIENT_LOCK'
  | 'PATIENT_UNLOCK'
  | 'PATIENT_DATA_VIEW'
  | 'PASSWORD_CHANGE'
  | 'CMS_LOGIN'
  | 'CMS_LOGIN_FAILED'
  | 'CMS_LOGOUT'
  | 'CMS_ACCOUNT_CREATE'
  | 'CMS_ACCOUNT_LOCK'
  | 'CMS_ACCOUNT_UNLOCK'
  | 'SYSTEM_RESTORE'
  | 'SYSTEM_RESTORE_FAILED'
  | 'SYSTEM_BACKUP'
  | 'SYSTEM_BACKUP_FAILED'
  | 'ANOMALY_DETECTED'
  | 'ANOMALY_RULE_UPDATE'
  | 'AUDIT_LOG_EXPORT'
  | 'RUNTIME_CONFIG_UPDATE'
  | 'TRIAGE_KEYWORD_CREATE'
  | 'TRIAGE_KEYWORD_UPDATE'
  | 'TRIAGE_KEYWORD_DELETE'
  | 'TRIAGE_ALERT_CLAIM'
  | 'TRIAGE_ALERT_ESCALATE'
  | 'TRIAGE_ALERT_FAILSAFE'
  | 'TRIAGE_ALERT_CONTACT'
  | 'TRIAGE_ALERT_PATIENT_RESPONSE'
  | 'TRIAGE_ALERT_RESOLVE'
  | 'EMAIL_TEMPLATE_UPDATE'
  | 'EMAIL_TEMPLATE_TEST_SEND'
  | 'CONTENT_CREATE'
  | 'CONTENT_UPDATE'
  | 'CONTENT_DELETE'
  | 'CONTENT_PUBLISH'
  | 'CONTENT_UNPUBLISH'
  | 'CONTENT_TOGGLE_ACTIVE'
  | 'TRIAGE_ALERT_RELEASE'
  | 'TRIAGE_ALERT_FALSE_ALARM'
  | 'TRIAGE_ALERT_MESSAGE'

export type AuditTargetType =
  | 'DOCUMENT'
  | 'PATIENT'
  | 'ADMIN'
  | 'DOCTOR'
  | 'SYSTEM'
  | 'RULE'
  | 'CONFIG'
  | 'TRIAGE_KEYWORD'
  | 'TRIAGE_ALERT'
  | 'EMAIL_TEMPLATE'
  | 'ARTICLE'
  | 'FAQ'
  | 'ARTICLE_TOPIC'
  | 'CATALOG'

export interface AuditLog {
  id: number
  occurredAt: string
  actorType: string
  actorRole: string | null
  actorId: number | null
  actorEmail: string | null
  action: AuditAction
  targetType: string | null
  targetId: string | null
  detail: string | null
  ipAddress: string
  // Vị trí ước tính theo IP, chụp lúc ghi log; null với log cũ (trước V22) hoặc IP không tra được.
  ipLocation: string | null
  userAgent: string
}

export interface AuditLogPage {
  items: AuditLog[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface AuditLogFilter {
  from?: string
  to?: string
  action?: AuditAction
  targetType?: AuditTargetType
  /** id tài khoản CMS đã thực hiện thao tác (SCR-AD-06 bộ lọc "Người dùng"). */
  actorId?: number
  q?: string
}

export async function listAuditLogs(filter: AuditLogFilter & { page?: number; size?: number }) {
  try {
    const { data } = await cmsApiClient.get<AuditLogPage>('/cms/audit-logs', { params: filter })
    return data
  } catch (error) {
    throw extractErrorMessage(error, 'Không thể tải nhật ký hoạt động.')
  }
}

export type AnomalyMetric = 'ACTIONS' | 'DISTINCT_TARGETS' | 'DISTINCT_IPS'

export interface AuditAnomalyRule {
  code: string
  name: string
  actions: AuditAction[]
  metric: AnomalyMetric
  threshold: number
  windowMinutes: number
  enabled: boolean
  updatedAt: string
  updatedBy: string | null
}

export interface UpdateAuditAnomalyRulePayload {
  threshold: number
  windowMinutes: number
  enabled: boolean
}

export async function listAnomalyRules() {
  try {
    const { data } = await cmsApiClient.get<AuditAnomalyRule[]>('/cms/audit-logs/rules')
    return data
  } catch (error) {
    throw extractErrorMessage(error, 'Không thể tải danh sách quy tắc cảnh báo.')
  }
}

export async function updateAnomalyRule(code: string, payload: UpdateAuditAnomalyRulePayload) {
  try {
    const { data } = await cmsApiClient.put<AuditAnomalyRule>(`/cms/audit-logs/rules/${code}`, payload)
    return data
  } catch (error) {
    throw extractErrorMessage(error, 'Không thể lưu quy tắc cảnh báo.')
  }
}

export type AuditExportFormat = 'CSV' | 'EXCEL'

async function readBlobErrorMessage(error: unknown, fallback: string): Promise<Error> {
  const data = (error as { response?: { data?: unknown } })?.response?.data
  if (data instanceof Blob) {
    try {
      const body = JSON.parse(await data.text()) as { message?: string }
      if (body.message) return new Error(body.message)
    } catch {
      // Body khong phai JSON -> dung cau mac dinh ben duoi.
    }
  }
  return extractErrorMessage(error, fallback)
}

function fileNameFromHeader(header: string | undefined, fallback: string) {
  const match = header?.match(/filename="?([^";]+)"?/i)
  return match ? match[1] : fallback
}

export async function exportAuditLogs(filter: AuditLogFilter, format: AuditExportFormat) {
  try {
    const response = await cmsApiClient.get<Blob>('/cms/audit-logs/export', {
      params: { ...filter, format },
      responseType: 'blob',
      timeout: 60000,
    })

    const fallbackName = `GastroAI-AuditLog.${format === 'CSV' ? 'csv' : 'xlsx'}`
    const filename = fileNameFromHeader(response.headers['content-disposition'], fallbackName)

    const objectUrl = URL.createObjectURL(response.data)
    const link = document.createElement('a')
    link.href = objectUrl
    link.download = filename
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    setTimeout(() => URL.revokeObjectURL(objectUrl), 1000)
  } catch (error) {
    throw await readBlobErrorMessage(error, 'Không thể xuất nhật ký hoạt động.')
  }
}