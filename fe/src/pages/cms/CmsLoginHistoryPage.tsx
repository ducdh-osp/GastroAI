import { Alert, Button, Card, Pagination, Space, Spin, Table, Tag, Tooltip, Typography } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { useEffect, useRef, useState } from 'react'
import { getCmsLoginHistory } from '../../api/cmsAuth'
import type { LoginHistoryItem } from '../../api/auth'
import { CmsAppShell } from '../../components/cms/CmsAppShell'
import { IpLocationText } from '../../components/cms/IpLocation'
import { formatIp } from '../../lib/format'
import { KeyOutlined } from '@ant-design/icons'
import { useNavigate } from 'react-router-dom'
const { Title, Text } = Typography

function pageSizeForViewport(height: number): number {
  // Reserve space for the page heading, card padding and pager so the table uses
  // the available height instead of leaving a large blank area below a fixed page.
  return Math.max(4, Math.min(20, Math.floor((height - 400) / 50)))
}

type LoginStatus = 'SUCCESS' | 'FAILURE' | 'BLOCKED'

const statusLabels: Record<LoginStatus, string> = {
  SUCCESS: 'Thành công',
  FAILURE: 'Thất bại',
  BLOCKED: 'Đã chặn',
}

const statusColors: Record<LoginStatus, string> = {
  SUCCESS: 'green',
  FAILURE: 'orange',
  BLOCKED: 'red',
}

function formatDateTime(iso: string): string {
  try {
    return new Date(iso).toLocaleString('vi-VN', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    })
  } catch {
    return iso
  }
}

const columns: ColumnsType<LoginHistoryItem> = [
  {
    title: 'Thời gian',
    dataIndex: 'attemptedAt',
    key: 'attemptedAt',
    width: 180,
    render: (val: string) => formatDateTime(val),
  },
  {
    title: 'Thiết bị',
    key: 'device',
    width: 280,
    render: (_, record) => (
      <Tooltip title={record.userAgent ?? undefined}>
        <Text strong className="cursor-help">{record.deviceLabel ?? 'Không rõ thiết bị'}</Text>
      </Tooltip>
    ),
  },
  {
    title: 'Địa chỉ IP',
    key: 'ip',
    width: 160,
    render: (_, record) => (
      <>
        <Tooltip title={record.ipAddress} placement="topLeft">
          <Text code>{record.ipAddress ? formatIp(record.ipAddress) : '—'}</Text>
        </Tooltip>
        <IpLocationText location={record.ipLocation} />
      </>
    ),
  },
  {
    title: 'Lý do thất bại',
    dataIndex: 'failureReason',
    key: 'failureReason',
    width: 220,
    render: (val: string | null) =>
      val ? (
        <Text type="danger" className="block truncate" title={val}>{val}</Text>
      ) : (
        <Text type="secondary">—</Text>
      ),
  },
  {
    title: 'Trạng thái',
    dataIndex: 'outcome',
    key: 'outcome',
    width: 130,
    render: (outcome: string) => {
      const status = outcome as LoginStatus
      return <Tag color={statusColors[status] ?? 'default'}>{statusLabels[status] ?? outcome}</Tag>
    },
  },
]

export default function CmsLoginHistoryPage() {
  const [items, setItems] = useState<LoginHistoryItem[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [retryCount, setRetryCount] = useState(0)
  const [page, setPage] = useState(0)
  const [totalElements, setTotalElements] = useState(0)
  const [recentFailureCount, setRecentFailureCount] = useState(0)
  const [alertDismissed, setAlertDismissed] = useState(() => {
    try {
      return sessionStorage.getItem('dismissed_cms_login_security_alert') === 'true'
    } catch {
      return false
    }
  })
  const [pageSize, setPageSize] = useState(() => pageSizeForViewport(window.innerHeight))
  const previousPageSize = useRef(pageSize)
  const requestId = useRef(0)
  const navigate = useNavigate()

  function handleDismissAlert() {
    setAlertDismissed(true)
    try {
      sessionStorage.setItem('dismissed_cms_login_security_alert', 'true')
    } catch {
      // Ignore sessionStorage issues
    }
  }

  useEffect(() => {
    function updatePageSize() {
      setPageSize(pageSizeForViewport(window.innerHeight))
    }

    window.addEventListener('resize', updatePageSize)
    return () => window.removeEventListener('resize', updatePageSize)
  }, [])

  useEffect(() => {
    if (previousPageSize.current !== pageSize) {
      previousPageSize.current = pageSize
      setPage(0)
    }
  }, [pageSize])

  useEffect(() => {
    const currentRequestId = ++requestId.current
    setLoading(true)
    setError(null)
    getCmsLoginHistory(page, pageSize)
      .then((res) => {
        if (currentRequestId !== requestId.current) return
        setItems(res.items)
        setTotalElements(res.totalElements)
        setRecentFailureCount(res.recentFailureCount)
      })
      .catch((err: unknown) => {
        if (currentRequestId !== requestId.current) return
        const msg =
          (err as { response?: { data?: { message?: string } } })?.response?.data?.message ??
          'Không thể tải lịch sử đăng nhập.'
        setError(msg)
      })
      .finally(() => { if (currentRequestId === requestId.current) setLoading(false) })
  }, [page, pageSize, retryCount])

  return (
    <CmsAppShell>
      <div className="flex h-[calc(100svh-7.5rem)] min-h-0 flex-col gap-4 overflow-hidden sm:h-[calc(100svh-8.5rem)]">
        <div className="shrink-0">
          <Text type="secondary">Bảo mật tài khoản</Text>
          <Title level={2} className="mb-1! mt-1!">Lịch sử đăng nhập</Title>
          <Text type="secondary">Các lần đăng nhập gần đây vào tài khoản quản trị của bạn.</Text>
        </div>

        {error && <Alert type="error" showIcon title={error} className="shrink-0"
          action={<Button loading={loading} onClick={() => setRetryCount((count) => count + 1)}>Thử lại</Button>} />}

        {!error && !loading && recentFailureCount > 0 && !alertDismissed && (
          <Alert
            className="shrink-0 rounded-xl"
            type="warning"
            showIcon
            closable
            onClose={handleDismissAlert}
            title="Có hoạt động cần kiểm tra"
            description={
              <div className="flex flex-col items-start gap-2">
                <span>
                  {recentFailureCount} lần đăng nhập hoặc đổi mật khẩu không thành công trong 7 ngày qua. Nếu không phải bạn, hãy đổi mật khẩu ngay.
                </span>
                <Space size="small">
                  <Button size="small" type="primary" icon={<KeyOutlined />} onClick={() => navigate('/cms/change-password')}>
                    Đổi mật khẩu
                  </Button>
                  <Button size="small" onClick={handleDismissAlert}>
                    Đã hiểu
                  </Button>
                </Space>
              </div>
            }
          />
        )}

        <Card
          className="min-h-0 flex-1 overflow-hidden rounded-2xl border-black/5 shadow-sm dark:border-neutral-700! dark:bg-neutral-800!"
          styles={{ body: { display: 'flex', height: '100%', minHeight: 0, flexDirection: 'column', overflow: 'hidden' } }}
        >
          <div className="min-h-0 flex-1 overflow-y-auto">
            <Spin spinning={loading}>
              <Table<LoginHistoryItem>
                columns={columns}
                dataSource={items}
                rowKey="id"
                pagination={false}
                scroll={{ x: 970 }}
                tableLayout="fixed"
                locale={{ emptyText: error ? 'Lỗi tải dữ liệu' : 'Chưa có lịch sử đăng nhập' }}
              />
            </Spin>
          </div>

          {totalElements > pageSize && (
            <div className="mt-auto flex shrink-0 justify-end pt-4">
              <Pagination
                current={page + 1}
                pageSize={pageSize}
                total={totalElements}
                onChange={(p) => setPage(p - 1)}
                showSizeChanger={false}
              />
            </div>
          )}
        </Card>
      </div>
    </CmsAppShell>
  )
}
