import { useAppFeedback } from '../../hooks/useAppFeedback'
import {
  AuditOutlined,
  DownloadOutlined,
  EyeOutlined,
  FileExcelOutlined,
  FileTextOutlined,
  ReloadOutlined,
} from '@ant-design/icons'
import {
  Alert,
  Button,
  Card,
  DatePicker,
  Descriptions,
  Drawer,
  Dropdown,
  Input,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Tooltip,
  Typography,
} from 'antd'
import type { ColumnsType } from 'antd/es/table'
import type { Dayjs } from 'dayjs'
import { useEffect, useState } from 'react'
import {
  exportAuditLogs,
  listAuditLogs,
  type AuditAction,
  type AuditExportFormat,
  type AuditLog,
  type AuditLogFilter,
  type AuditTargetType,
} from '../../api/cmsAuditLogs'
import { listCmsAccounts } from '../../api/cmsRbac'
import { AuditAnomalyRulesTab } from '../../components/cms/AuditAnomalyRulesTab'
import { CmsAppShell } from '../../components/cms/CmsAppShell'
import { CMS_ROLE_LABEL } from '../../components/cms/cmsNav'
import { AuditDetail, type AuditCodeLabels } from '../../components/cms/AuditDetail'
import { isServerTask } from '../../lib/auditDetail'
import { IpLocationText } from '../../components/cms/IpLocation'
import { formatDateTime, formatIp } from '../../lib/format'

const { Title, Text } = Typography
const { RangePicker } = DatePicker
const PAGE_SIZE = 20

const ACTION_LABEL: Record<AuditAction, string> = {
  DOCUMENT_UPLOAD: 'Tải lên tài liệu',
  DOCUMENT_REPLACE: 'Tải bản thay thế',
  DOCUMENT_NEW_VERSION: 'Tải phiên bản mới',
  DOCUMENT_ACTIVATE_VERSION: 'Kích hoạt phiên bản',
  DOCUMENT_APPROVE_CONTENT: 'Xác nhận nội dung tài liệu',
  DOCUMENT_UPDATE_INFO: 'Đổi thông tin tài liệu',
  DOCUMENT_PUBLISH: 'Đăng tài liệu',
  DOCUMENT_UNPUBLISH: 'Gỡ tài liệu',
  DOCUMENT_DELETE_VERSION: 'Xoá phiên bản',
  DOCUMENT_DELETE: 'Xoá tài liệu',
  DOCUMENT_RETRY: 'Thử xử lý lại tài liệu',
  RBAC_ROLE_CHANGE: 'Đổi vai trò',
  PATIENT_LOCK: 'Khoá bệnh nhân',
  PATIENT_UNLOCK: 'Mở khoá bệnh nhân',
  PATIENT_DATA_VIEW: 'Xem dữ liệu bệnh nhân',
  PASSWORD_CHANGE: 'Đổi mật khẩu',
  CMS_LOGIN: 'Đăng nhập CMS',
  CMS_LOGIN_FAILED: 'Đăng nhập CMS thất bại',
  CMS_LOGOUT: 'Đăng xuất CMS',
  SYSTEM_RESTORE: 'Khôi phục dữ liệu',
  SYSTEM_RESTORE_FAILED: 'Khôi phục dữ liệu thất bại',
  SYSTEM_BACKUP: 'Sao lưu tự động',
  SYSTEM_BACKUP_FAILED: 'Sao lưu tự động thất bại',
  ANOMALY_DETECTED: 'Cảnh báo bất thường',
  ANOMALY_RULE_UPDATE: 'Sửa quy tắc cảnh báo',
  AUDIT_LOG_EXPORT: 'Xuất nhật ký',
  RUNTIME_CONFIG_UPDATE: 'Đổi cấu hình RAG/Triage',
  TRIAGE_KEYWORD_CREATE: 'Thêm từ khoá cấp cứu',
  TRIAGE_KEYWORD_UPDATE: 'Sửa từ khoá cấp cứu',
  TRIAGE_KEYWORD_DELETE: 'Xoá từ khoá cấp cứu',
  TRIAGE_ALERT_CLAIM: 'Tiếp nhận cảnh báo cấp cứu',
  TRIAGE_ALERT_RESOLVE: 'Xử lý xong cảnh báo cấp cứu',
  EMAIL_TEMPLATE_UPDATE: 'Sửa mẫu email',
  EMAIL_TEMPLATE_TEST_SEND: 'Gửi thử mẫu email',
  CONTENT_CREATE: 'Thêm nội dung',
  CONTENT_UPDATE: 'Sửa nội dung',
  CONTENT_DELETE: 'Xoá nội dung',
  CONTENT_PUBLISH: 'Đăng nội dung',
  CONTENT_UNPUBLISH: 'Gỡ nội dung',
  CONTENT_TOGGLE_ACTIVE: 'Bật/tắt mục danh mục',
  TRIAGE_ALERT_RELEASE: 'Trả lại cảnh báo cấp cứu',
  TRIAGE_ALERT_FALSE_ALARM: 'Đánh dấu báo nhầm/spam',
  TRIAGE_ALERT_MESSAGE: 'Nhắn tin cho bệnh nhân',
  // Cùng chữ với file xuất (AuditLogExportService.actionLabel) để màn hình và file khớp nhau.
  TRIAGE_ALERT_ESCALATE: 'Chuyển cảnh báo sang Cần can thiệp',
  TRIAGE_ALERT_FAILSAFE: 'Failsafe cảnh báo khẩn cấp',
  TRIAGE_ALERT_CONTACT: 'Ghi kết quả liên hệ khẩn cấp',
  TRIAGE_ALERT_PATIENT_RESPONSE: 'Bệnh nhân trả lời hỏi thăm',
  CMS_ACCOUNT_CREATE: 'Tạo tài khoản CMS',
  CMS_ACCOUNT_LOCK: 'Khoá tài khoản CMS',
  CMS_ACCOUNT_UNLOCK: 'Mở khoá tài khoản CMS',
}

const ACTION_COLOR: Partial<Record<AuditAction, string>> = {
  DOCUMENT_DELETE: 'red',
  DOCUMENT_DELETE_VERSION: 'red',
  PATIENT_LOCK: 'orange',
  PATIENT_UNLOCK: 'green',
  PATIENT_DATA_VIEW: 'blue',
  RBAC_ROLE_CHANGE: 'purple',
  PASSWORD_CHANGE: 'gold',
  SYSTEM_RESTORE: 'magenta',
  SYSTEM_RESTORE_FAILED: 'red',
  SYSTEM_BACKUP: 'green',
  SYSTEM_BACKUP_FAILED: 'red',
  CMS_LOGIN_FAILED: 'orange',
  ANOMALY_DETECTED: 'volcano',
  ANOMALY_RULE_UPDATE: 'cyan',
  AUDIT_LOG_EXPORT: 'geekblue',
  RUNTIME_CONFIG_UPDATE: 'purple',
  TRIAGE_KEYWORD_DELETE: 'red',
  TRIAGE_ALERT_CLAIM: 'orange',
  TRIAGE_ALERT_RESOLVE: 'green',
  EMAIL_TEMPLATE_UPDATE: 'purple',
  CONTENT_DELETE: 'red',
  CONTENT_UNPUBLISH: 'orange',
  TRIAGE_ALERT_RELEASE: 'gold',
  TRIAGE_ALERT_ESCALATE: 'red',
  TRIAGE_ALERT_FAILSAFE: 'volcano',
  CMS_ACCOUNT_CREATE: 'blue',
  CMS_ACCOUNT_LOCK: 'orange',
  CMS_ACCOUNT_UNLOCK: 'green',
  TRIAGE_ALERT_FALSE_ALARM: 'volcano',
  TRIAGE_ALERT_MESSAGE: 'blue',
}

const TARGET_LABEL: Record<AuditTargetType, string> = {
  DOCUMENT: 'Tài liệu',
  PATIENT: 'Bệnh nhân',
  ADMIN: 'Tài khoản Admin',
  SYSTEM: 'Hệ thống',
  RULE: 'Quy tắc cảnh báo',
  CONFIG: 'Cấu hình hệ thống',
  TRIAGE_KEYWORD: 'Từ khoá cấp cứu',
  TRIAGE_ALERT: 'Cảnh báo cấp cứu',
  EMAIL_TEMPLATE: 'Mẫu email',
  ARTICLE: 'Bài viết',
  FAQ: 'Câu hỏi thường gặp',
  ARTICLE_TOPIC: 'Chủ đề bài viết',
  CATALOG: 'Danh mục chuẩn hoá',
}

const ACTOR_LABEL: Record<string, string> = {
  ADMIN: 'Admin',
  CONTENT_EDITOR: 'Biên tập',
  CONTENT_AUTHOR: 'Cộng tác viên nội dung',
  OPERATIONS: 'Giám sát vận hành',
  SYSTEM: 'Hệ thống',
}

// Nhãn cho mã xuất hiện trong cột Chi tiết. Vai trò dùng tên đầy đủ như trang Phân quyền nhân sự.
const CODE_LABELS: AuditCodeLabels = {
  actions: ACTION_LABEL,
  targets: TARGET_LABEL,
  roles: { ...CMS_ROLE_LABEL },
}

function actorLabel(log: { actorRole: string | null; actorType: string }) {
  const value = log.actorRole ?? log.actorType
  return ACTOR_LABEL[value] ?? value
}

const actionOptions = (Object.keys(ACTION_LABEL) as AuditAction[]).map((value) => ({
  value,
  label: ACTION_LABEL[value],
}))

const targetOptions = (Object.keys(TARGET_LABEL) as AuditTargetType[]).map((value) => ({
  value,
  label: TARGET_LABEL[value],
}))

const exportMenuItems = [
  { key: 'EXCEL', label: 'Excel (.xlsx)', icon: <FileExcelOutlined /> },
  { key: 'CSV', label: 'CSV (.csv)', icon: <FileTextOutlined /> },
]

function targetText(log: AuditLog) {
  if (!log.targetType) return '—'
  const label = TARGET_LABEL[log.targetType as AuditTargetType] ?? log.targetType
  return log.targetId ? `${label} #${log.targetId}` : label
}

export default function CmsAuditLogsPage() {
  const message = useAppFeedback()
  const [data, setData] = useState<AuditLog[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [page, setPage] = useState(1)
  const [total, setTotal] = useState(0)
  const [range, setRange] = useState<[Dayjs, Dayjs] | null>(null)
  const [keyword, setKeyword] = useState('')
  const [filter, setFilter] = useState<AuditLogFilter>({})
  const [selected, setSelected] = useState<AuditLog | null>(null)
  const [exporting, setExporting] = useState(false)
  // SCR-AD-06 §2 - bộ lọc "Người dùng": chọn 1 nhân sự CMS (tài khoản bảng admins).
  const [actorOptions, setActorOptions] = useState<{ value: number; label: string }[]>([])
  const [actorError, setActorError] = useState<string | null>(null)
  const [actorRetryCount, setActorRetryCount] = useState(0)

  useEffect(() => {
    let active = true
    setActorError(null)
    listCmsAccounts({ size: 100 })
      .then((result) => {
        if (!active) return
        setActorOptions(result.items
          .map((account) => ({
            value: account.id,
            label: account.fullName ? `${account.fullName} (${account.email})` : account.email,
          })))
      })
      .catch((err: Error) => {
        if (active) setActorError(err.message || 'Không thể tải danh sách nhân sự cho bộ lọc.')
      })
    return () => {
      active = false
    }
  }, [actorRetryCount])

  useEffect(() => {
    let cancelled = false
    async function load() {
      setLoading(true)
      setError(null)
      try {
        const result = await listAuditLogs({ ...filter, page: page - 1, size: PAGE_SIZE })
        if (cancelled) return
        setData(result.items)
        setTotal(result.totalElements)
      } catch (err) {
        if (cancelled) return
        setError(err instanceof Error ? err.message : 'Không thể tải nhật ký hoạt động.')
      } finally {
        if (!cancelled) setLoading(false)
      }
    }
    void load()
    return () => { cancelled = true }
  }, [filter, page])

  function applyFilter(patch: Partial<AuditLogFilter>) {
    setFilter((current) => ({ ...current, ...patch }))
    setPage(1)
  }

  function changeRange(values: [Dayjs, Dayjs] | null) {
    setRange(values)
    applyFilter({
      from: values ? values[0].format('YYYY-MM-DD') : undefined,
      to: values ? values[1].format('YYYY-MM-DD') : undefined,
    })
  }

  function resetFilter() {
    setRange(null)
    setKeyword('')
    setFilter({})
    setPage(1)
  }

  async function handleExport(format: AuditExportFormat) {
    setExporting(true)
    try {
      await exportAuditLogs(filter, format)
      message.success(`Đã xuất ${total} bản ghi ra file ${format === 'CSV' ? 'CSV' : 'Excel'}`)
    } catch (err) {
      message.error(err instanceof Error ? err.message : 'Không thể xuất nhật ký hoạt động.')
    } finally {
      setExporting(false)
    }
  }

  const columns: ColumnsType<AuditLog> = [
    {
      title: 'Thời gian',
      dataIndex: 'occurredAt',
      key: 'occurredAt',
      width: 170,
      render: formatDateTime,
    },
    {
      title: 'Người thực hiện',
      key: 'actor',
      width: 240,
      render: (_, log) => (
        <div>
          <div className="font-medium">{log.actorEmail ?? '—'}</div>
          <Text type="secondary" className="text-xs">{actorLabel(log)}</Text>
        </div>
      ),
    },
    {
      title: 'Hành động',
      dataIndex: 'action',
      key: 'action',
      width: 190,
      render: (action: AuditAction) => (
        <Tag color={ACTION_COLOR[action]}>{ACTION_LABEL[action] ?? action}</Tag>
      ),
    },
    {
      title: 'Đối tượng',
      key: 'target',
      width: 170,
      render: (_, log) => targetText(log),
    },
    {
      title: 'Chi tiết',
      dataIndex: 'detail',
      key: 'detail',
      render: (detail: string | null) => <AuditDetail detail={detail} compact labels={CODE_LABELS} />,
    },
    {
      title: 'IP',
      dataIndex: 'ipAddress',
      key: 'ipAddress',
      width: 140,
      render: (ip: string, log) => isServerTask(log) ? (
        <>
          <span>Máy chủ</span>
          <Text type="secondary" className="block text-xs">Tác vụ tự động</Text>
        </>
      ) : (
        <>
          <Tooltip title={<><div>{ip}</div><div>{log.userAgent}</div></>} placement="topLeft">
            <span>{formatIp(ip)}</span>
          </Tooltip>
          <IpLocationText location={log.ipLocation} />
        </>
      ),
    },
    {
      title: '',
      key: 'view',
      width: 60,
      fixed: 'right',
      render: (_, log) => (
        <Tooltip title="Xem chi tiết">
          <Button
            type="text"
            icon={<EyeOutlined />}
            onClick={(event) => {
              event.stopPropagation()
              setSelected(log)
            }}
          />
        </Tooltip>
      ),
    },
  ]

  return <CmsAppShell><div className="w-full">
    <div className="mb-6">
      <Text type="secondary">Hệ thống</Text>
      <Title level={2} className="mb-1! mt-1!"><AuditOutlined className="mr-2" />Nhật ký hoạt động</Title>
    </div>

    {actorError && <Alert type="error" title={actorError} showIcon className="mb-4"
      action={<Button onClick={() => setActorRetryCount((count) => count + 1)}>Thử lại</Button>} />}
    {error && <Alert type="error" title={error} showIcon className="mb-4"
      action={<Button loading={loading} onClick={() => setFilter((current) => ({ ...current }))}>Thử lại</Button>} />}

    <Card className="rounded-2xl border-black/5 shadow-sm dark:border-neutral-700! dark:bg-neutral-800!">
      <Tabs
        items={[
          {
            key: 'logs',
            label: 'Nhật ký',
            children: (
              <>
                <Space className="mb-4" wrap>
                  <RangePicker
                    value={range}
                    onChange={(values) => changeRange(values as [Dayjs, Dayjs] | null)}
                    format="DD/MM/YYYY"
                    placeholder={['Từ ngày', 'Đến ngày']}
                  />
                  <Select
                    allowClear
                    placeholder="Tất cả hành động"
                    value={filter.action}
                    onChange={(value?: AuditAction) => applyFilter({ action: value })}
                    options={actionOptions}
                    style={{ width: 210 }}
                  />
                  <Select
                    allowClear
                    showSearch
                    optionFilterProp="label"
                    placeholder="Tất cả người dùng"
                    value={filter.actorId}
                    onChange={(value?: number) => applyFilter({ actorId: value })}
                    options={actorOptions}
                    notFoundContent="Không có nhân sự phù hợp"
                    style={{ width: 240 }}
                  />
                  <Select
                    allowClear
                    placeholder="Tất cả đối tượng"
                    value={filter.targetType}
                    onChange={(value?: AuditTargetType) => applyFilter({ targetType: value })}
                    options={targetOptions}
                    style={{ width: 180 }}
                  />
                  <Input.Search
                    allowClear
                    placeholder="Email, chi tiết hoặc mã đối tượng"
                    value={keyword}
                    onChange={(e) => setKeyword(e.target.value)}
                    onSearch={(value) => applyFilter({ q: value.trim() || undefined })}
                    style={{ width: 280 }}
                  />
                  <Button icon={<ReloadOutlined />} onClick={resetFilter}>Đặt lại</Button>
                  <Dropdown
                    disabled={exporting || total === 0}
                    menu={{
                      items: exportMenuItems,
                      onClick: ({ key }) => void handleExport(key as AuditExportFormat),
                    }}
                  >
                    <Button type="primary" icon={<DownloadOutlined />} loading={exporting}>
                      Xuất file
                    </Button>
                  </Dropdown>
                </Space>

                <Table<AuditLog>
                  rowKey="id"
                  loading={loading}
                  columns={columns}
                  dataSource={data}
                  scroll={{ x: 1100 }}
                  onRow={(log) => ({ onClick: () => setSelected(log), className: 'cursor-pointer' })}
                  pagination={{
                    current: page,
                    pageSize: PAGE_SIZE,
                    total,
                    showSizeChanger: false,
                    showTotal: (count) => `${count} bản ghi`,
                    onChange: (next) => setPage(next),
                  }}
                />
              </>
            ),
          },
          {
            key: 'rules',
            label: 'Quy tắc cảnh báo',
            children: <AuditAnomalyRulesTab actionLabel={ACTION_LABEL} />,
          },
        ]}
      />
    </Card>

    <Drawer
      title="Chi tiết hoạt động"
      open={selected !== null}
      onClose={() => setSelected(null)}
      size="large"
      destroyOnHidden
    >
      {selected && (
        <Descriptions column={1} bordered size="small" styles={{ label: { width: 150, whiteSpace: 'nowrap' } }}>
          <Descriptions.Item label="Mã log">#{selected.id}</Descriptions.Item>
          <Descriptions.Item label="Thời gian">{formatDateTime(selected.occurredAt)}</Descriptions.Item>
          <Descriptions.Item label="Người thực hiện">
            <Space wrap size={4}>
              <span>{selected.actorEmail ?? '—'}</span>
              <Tag>{actorLabel(selected)}</Tag>
              {selected.actorId !== null && <Text type="secondary">#{selected.actorId}</Text>}
            </Space>
          </Descriptions.Item>
          <Descriptions.Item label="Hành động">
            <Space wrap size={4}>
              <Tag color={ACTION_COLOR[selected.action]}>{ACTION_LABEL[selected.action] ?? selected.action}</Tag>
              <Text type="secondary" className="text-xs">{selected.action}</Text>
            </Space>
          </Descriptions.Item>
          <Descriptions.Item label="Đối tượng">{targetText(selected)}</Descriptions.Item>
          <Descriptions.Item label="Chi tiết">
            <AuditDetail detail={selected.detail} labels={CODE_LABELS} />
          </Descriptions.Item>
          <Descriptions.Item label="Địa chỉ IP">
            {isServerTask(selected) ? (
              <Text type="secondary">Không có - tác vụ tự động chạy trên máy chủ</Text>
            ) : (
              <>
                <span>{formatIp(selected.ipAddress)}</span>
                <IpLocationText location={selected.ipLocation} />
              </>
            )}
          </Descriptions.Item>
          <Descriptions.Item label="Thiết bị">
            {isServerTask(selected) ? (
              <Text type="secondary">Máy chủ GastroAI (tác vụ nền)</Text>
            ) : (
              <div className="break-words text-xs">{selected.userAgent}</div>
            )}
          </Descriptions.Item>
        </Descriptions>
      )}
    </Drawer>
  </div></CmsAppShell>
}
