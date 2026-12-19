import { useAppFeedback } from '../../hooks/useAppFeedback'
import {
  BellOutlined,
  EyeOutlined,
  InfoCircleOutlined,
  LinkOutlined,
  ReloadOutlined,
  SendOutlined,
  SoundOutlined,
  UsergroupAddOutlined,
} from '@ant-design/icons'
import {
  Alert,
  App,
  Button,
  Card,
  Descriptions,
  Form,
  Input,
  Modal,
  Radio,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Tooltip,
  Typography,
} from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { useCallback, useEffect, useState } from 'react'
import {
  estimateBroadcastRecipients,
  getBroadcastAnnouncements,
  sendBroadcastNotification,
  type BroadcastAnnouncement,
  type BroadcastEstimate,
  type SendBroadcastRequest,
} from '../../api/notifications'
import { CmsAppShell } from '../../components/cms/CmsAppShell'
import { extractErrorMessage } from '../../lib/errors'

const { Title, Text } = Typography
const { TextArea } = Input

const TARGET_GROUP_OPTIONS = [
  { value: 'ALL', label: 'Tất cả bệnh nhân (Toàn hệ thống)' },
  { value: 'ACTIVE_30_DAYS', label: 'Bệnh nhân hoạt động trong 30 ngày qua' },
  { value: 'RECENT_TRIAGE', label: 'Bệnh nhân có cảnh báo Triage (30 ngày qua)' },
]

function targetGroupLabel(group?: string): string {
  if (!group || group === 'ALL' || group === 'ALL_PATIENTS') {
    return 'Tất cả bệnh nhân'
  }
  const found = TARGET_GROUP_OPTIONS.find((item) => item.value === group)
  return found ? found.label : group
}

export function CmsBroadcastPage() {
  const { modal } = App.useApp()
  const notification = useAppFeedback()
  const [data, setData] = useState<BroadcastAnnouncement[]>([])
  const [loading, setLoading] = useState(false)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [page, setPage] = useState(0)
  const [pageSize, setPageSize] = useState(10)
  const [totalElements, setTotalElements] = useState(0)

  // Modal create
  const [createModalOpen, setCreateModalOpen] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [audienceMode, setAudienceMode] = useState<'ALL' | 'GROUP'>('ALL')
  const [previewModalOpen, setPreviewModalOpen] = useState(false)
  const [estimate, setEstimate] = useState<BroadcastEstimate | null>(null)
  const [estimateLoading, setEstimateLoading] = useState(false)
  const [form] = Form.useForm<SendBroadcastRequest>()

  // Detail modal
  const [selectedItem, setSelectedItem] = useState<BroadcastAnnouncement | null>(null)
  const [detailModalOpen, setDetailModalOpen] = useState(false)

  // Watch form values for live preview
  const previewTitle = Form.useWatch('title', form)
  const previewMessage = Form.useWatch('message', form)
  const watchedTargetGroup = Form.useWatch('targetGroup', form)

  useEffect(() => {
    if (!createModalOpen) return
    const targetGroup = watchedTargetGroup || 'ALL'
    let cancelled = false
    setEstimateLoading(true)
    estimateBroadcastRecipients(targetGroup)
      .then((res) => {
        if (!cancelled) setEstimate(res)
      })
      .catch(() => {
        if (!cancelled) setEstimate(null)
      })
      .finally(() => {
        if (!cancelled) setEstimateLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [createModalOpen, watchedTargetGroup])

  const loadData = useCallback(async (targetPage: number, targetSize: number) => {
    setLoading(true)
    setLoadError(null)
    try {
      const res = await getBroadcastAnnouncements(targetPage, targetSize)
      setData(res.content ?? res.items ?? [])
      setTotalElements(res.totalElements ?? 0)
    } catch (err) {
      setLoadError(extractErrorMessage(err, 'Không thể tải lịch sử thông báo broadcast').message)
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    void loadData(page, pageSize)
  }, [loadData, page, pageSize])

  const handleOpenCreateModal = () => {
    form.resetFields()
    setAudienceMode('ALL')
    form.setFieldsValue({
      targetGroup: 'ALL',
      sendWebSocket: true,
    })
    setCreateModalOpen(true)
  }

  const handleSendBroadcast = async (values: SendBroadcastRequest) => {
    setSubmitting(true)
    try {
      const created = await sendBroadcastNotification(values)
      notification.open({ type: 'success',
        title: 'Gửi broadcast thành công',
        description: `Đã gửi thông báo tới ${created.recipientCount} bệnh nhân.`,
      })
      setCreateModalOpen(false)
      if (page === 0) {
        void loadData(0, pageSize)
      } else {
        setPage(0)
      }
    } catch (err) {
      notification.open({ type: 'error',
        title: 'Gửi thất bại',
        description: extractErrorMessage(err, 'Không thể gửi thông báo broadcast').message,
      })
    } finally {
      setSubmitting(false)
    }
  }

  const handleConfirmBroadcast = (values: SendBroadcastRequest) => {
    const groupLabel = targetGroupLabel(values.targetGroup)
    const countText = estimate
      ? `${estimate.estimatedRecipients.toLocaleString('vi-VN')} bệnh nhân`
      : 'toàn bộ bệnh nhân thuộc nhóm đã chọn'
    modal.confirm({
      title: 'Xác nhận gửi broadcast',
      content: (
        <div className="space-y-1.5 text-sm text-slate-700 dark:text-slate-300">
          <p className="mb-0">
            Tiêu đề: <strong>{values.title}</strong>
          </p>
          <p className="mb-0">
            Đối tượng: <strong>{groupLabel}</strong>
          </p>
          <p className="mb-0">
            Ước tính gửi tới <strong>{countText}</strong> (đã tự động trừ những người tắt "Thông báo hệ thống" trong cài đặt cá nhân).
          </p>
          <p className="mb-0 font-medium text-red-600">
            Hành động này không thể thu hồi sau khi gửi.
          </p>
        </div>
      ),
      okText: 'Xác nhận gửi',
      cancelText: 'Hủy',
      centered: true,
      onOk: () => handleSendBroadcast(values),
    })
  }

  const handleViewDetail = (item: BroadcastAnnouncement) => {
    setSelectedItem(item)
    setDetailModalOpen(true)
  }

  const columns: ColumnsType<BroadcastAnnouncement> = [
    {
      title: 'ID',
      dataIndex: 'id',
      key: 'id',
      width: 70,
      render: (id: number) => <span className="font-mono text-xs text-slate-500">#{id}</span>,
    },
    {
      title: 'Tiêu đề thông báo',
      dataIndex: 'title',
      key: 'title',
      render: (title: string, record: BroadcastAnnouncement) => (
        <div>
          <div className="font-medium text-slate-900 dark:text-slate-100">{title}</div>
          <div className="text-xs text-slate-500 line-clamp-1 max-w-md dark:text-slate-400">{record.message}</div>
        </div>
      ),
    },
    {
      title: 'Đối tượng nhận',
      dataIndex: 'targetGroup',
      key: 'targetGroup',
      width: 170,
      render: (aud: string) => (
        <Tag color={!aud || aud === 'ALL' || aud === 'ALL_PATIENTS' ? 'blue' : 'purple'} icon={<UsergroupAddOutlined />}>
          {targetGroupLabel(aud)}
        </Tag>
      ),
    },
    {
      title: 'Số người nhận',
      dataIndex: 'recipientCount',
      key: 'recipientCount',
      width: 130,
      align: 'right',
      render: (count: number) => (
        <span className="font-semibold text-emerald-600 bg-emerald-50 px-2 py-0.5 rounded-full border border-emerald-200 text-xs dark:text-emerald-300 dark:bg-emerald-500/15 dark:border-emerald-800">
          {count.toLocaleString('vi-VN')} người
        </span>
      ),
    },
    {
      title: 'Thời gian gửi',
      dataIndex: 'createdAt',
      key: 'createdAt',
      width: 170,
      render: (dateStr: string) => (
        <span className="text-xs text-slate-600 dark:text-slate-400">
          {new Intl.DateTimeFormat('vi-VN', {
            dateStyle: 'short',
            timeStyle: 'short',
          }).format(new Date(dateStr))}
        </span>
      ),
    },
    {
      title: 'Thao tác',
      key: 'actions',
      width: 100,
      align: 'center',
      render: (_: unknown, record: BroadcastAnnouncement) => (
        <Tooltip title="Xem chi tiết">
          <Button
            type="text"
            icon={<EyeOutlined />}
            size="small"
            onClick={() => handleViewDetail(record)}
          />
        </Tooltip>
      ),
    },
  ]

  return (
    <CmsAppShell>
      <div className="space-y-6">
        {/* Header section */}
        <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
          <div>
            <div className="flex items-center gap-3">
              <div className="p-2.5 rounded-xl bg-teal-50 border border-teal-100 text-teal-600 text-xl flex items-center justify-center dark:bg-teal-500/15 dark:border-teal-800 dark:text-teal-300">
                <SoundOutlined />
              </div>
              <div>
                <Title level={3} className="!mb-0 text-slate-900 dark:text-white">
                  Thông báo Broadcast
                </Title>
                <Text type="secondary" className="text-xs">
                  Soạn và gửi thông báo hàng loạt tới người dùng
                </Text>
              </div>
            </div>
          </div>
          <Space>
            <Button
              icon={<ReloadOutlined />}
              onClick={() => loadData(page, pageSize)}
              loading={loading}
            >
              Làm mới
            </Button>
            <Button
              type="primary"
              icon={<SendOutlined />}
              onClick={handleOpenCreateModal}
              className="bg-teal-600 hover:bg-teal-500 shadow-sm"
            >
              Soạn thông báo mới
            </Button>
          </Space>
        </div>

        {/* Stats banner */}
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
          <Card className="rounded-xl border-slate-200/80 shadow-xs dark:border-neutral-700! dark:bg-neutral-800!">
            <div className="text-xs text-slate-500 font-medium dark:text-slate-400">Tổng đợt broadcast</div>
            <div className="text-2xl font-bold text-slate-800 mt-1 dark:text-slate-100">{totalElements}</div>
          </Card>
          <Card className="rounded-xl border-slate-200/80 shadow-xs dark:border-neutral-700! dark:bg-neutral-800!">
            <div className="text-xs text-slate-500 font-medium dark:text-slate-400">Đối tượng hỗ trợ</div>
            <div className="text-base font-semibold text-teal-700 mt-1 dark:text-teal-300">Toàn bộ bệnh nhân</div>
          </Card>
          <Card className="rounded-xl border-slate-200/80 shadow-xs dark:border-neutral-700! dark:bg-neutral-800!">
            <div className="text-xs text-slate-500 font-medium dark:text-slate-400">Kênh phát sóng</div>
            <div className="text-base font-semibold text-blue-600 mt-1 dark:text-blue-300">WebSocket + In-App Notification</div>
          </Card>
        </div>

        {loadError && <Alert type="error" title={loadError} showIcon className="mb-4"
          action={<Button loading={loading} onClick={() => void loadData(page, pageSize)}>Thử lại</Button>} />}
        {/* Announcements Table */}
        <Card className="rounded-xl border-slate-200/80 shadow-sm dark:border-neutral-700! dark:bg-neutral-800!" styles={{ body: { padding: 0 } }}>
          <Table
            columns={columns}
            dataSource={data}
            rowKey="id"
            loading={loading}
            pagination={{
              current: page + 1,
              pageSize: pageSize,
              total: totalElements,
              showSizeChanger: true,
              pageSizeOptions: ['10', '20', '50'],
              onChange: (p, s) => {
                setPage(s !== pageSize ? 0 : p - 1)
                setPageSize(s)
              },
            }}
          />
        </Card>

        {/* Modal Soạn thông báo mới */}
        <Modal
          title={
            <div className="flex items-center gap-2">
              <SoundOutlined className="text-teal-600" />
              <span>Soạn thông báo Broadcast mới</span>
            </div>
          }
          open={createModalOpen}
          onCancel={() => !submitting && setCreateModalOpen(false)}
          footer={[
            <Button key="cancel" onClick={() => setCreateModalOpen(false)} disabled={submitting}>
              Hủy bỏ
            </Button>,
            <Button key="preview" icon={<EyeOutlined />} onClick={() => setPreviewModalOpen(true)} disabled={submitting}>
              Xem trước
            </Button>,
            <Button
              key="submit"
              type="primary"
              icon={<SendOutlined />}
              loading={submitting}
              className="bg-teal-600 hover:bg-teal-500"
              onClick={() => form.submit()}
            >
              Gửi ngay
            </Button>,
          ]}
          width={720}
          destroyOnHidden
          centered
          styles={{
            header: {
              paddingBottom: 12,
              marginBottom: 0,
              borderBottom: '1px solid rgba(148, 163, 184, 0.25)',
            },
            body: {
              maxHeight: '66vh',
              overflowY: 'auto',
              paddingTop: 16,
              paddingBottom: 12,
              paddingRight: 8,
            },
            footer: {
              paddingTop: 12,
              marginTop: 0,
              borderTop: '1px solid rgba(148, 163, 184, 0.25)',
            },
          }}
        >
          <Form
            form={form}
            layout="vertical"
            onFinish={handleConfirmBroadcast}
            initialValues={{
              targetGroup: 'ALL',
              sendWebSocket: true,
            }}
          >
            <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
              {/* Cột trái: Form nhập liệu */}
              <div className="space-y-4">
                <Form.Item
                  name="title"
                  label={<span className="font-medium text-slate-700 dark:text-slate-300">Tiêu đề thông báo</span>}
                  rules={[
                    { required: true, whitespace: true, message: 'Vui lòng nhập tiêu đề thông báo' },
                    { min: 5, message: 'Tiêu đề tối thiểu 5 ký tự' },
                    { max: 160, message: 'Tiêu đề tối đa 160 ký tự' },
                  ]}
                >
                  <Input placeholder="Ví dụ: Cập nhật hệ thống hoặc tin tức mới" />
                </Form.Item>

                <Form.Item
                  name="message"
                  label={<span className="font-medium text-slate-700 dark:text-slate-300">Nội dung thông báo</span>}
                  rules={[
                    { required: true, whitespace: true, message: 'Vui lòng nhập nội dung thông báo' },
                    { min: 10, message: 'Nội dung tối thiểu 10 ký tự' },
                    { max: 2000, message: 'Nội dung tối đa 2000 ký tự' },
                  ]}
                >
                  <TextArea
                    rows={4}
                    placeholder="Nhập nội dung chi tiết thông báo gửi đến người dùng..."
                    showCount
                    maxLength={2000}
                  />
                </Form.Item>

                <Form.Item label={<span className="font-medium text-slate-700 dark:text-slate-300">Đối tượng nhận</span>}>
                  <Radio.Group
                    value={audienceMode}
                    onChange={(e) => {
                      const mode = e.target.value as 'ALL' | 'GROUP'
                      setAudienceMode(mode)
                      form.setFieldValue('targetGroup', mode === 'ALL' ? 'ALL' : 'ACTIVE_30_DAYS')
                    }}
                  >
                    <Radio value="ALL">Toàn bộ bệnh nhân</Radio>
                    <Radio value="GROUP">Chọn nhóm cụ thể</Radio>
                  </Radio.Group>
                </Form.Item>

                <Form.Item
                  name="targetGroup"
                  hidden={audienceMode === 'ALL'}
                  label={<span className="font-medium text-slate-700 dark:text-slate-300">Nhóm bệnh nhân cụ thể</span>}
                  rules={[{ required: true }]}
                >
                  <Select
                    options={TARGET_GROUP_OPTIONS.filter((opt) => opt.value !== 'ALL')}
                  />
                </Form.Item>

                <Alert
                  type="info"
                  showIcon
                  className="mb-6! text-xs"
                  title={
                    estimateLoading
                      ? 'Đang ước tính số bệnh nhân nhận thông báo...'
                      : estimate
                        ? `Ước tính gửi tới ${estimate.estimatedRecipients.toLocaleString('vi-VN')} bệnh nhân`
                        : 'Chưa ước tính được số người nhận'
                  }
                  description={
                    estimate
                      ? `Trong tổng số ${estimate.candidateCount.toLocaleString('vi-VN')} bệnh nhân thuộc nhóm đã chọn (đã trừ người tắt "Thông báo hệ thống").`
                      : undefined
                  }
                />

                <Form.Item
                  name="actionUrl"
                  label={
                    <span className="font-medium text-slate-700 dark:text-slate-300">
                      Đường dẫn liên kết (tùy chọn)
                    </span>
                  }
                  rules={[
                    { max: 255, message: 'Đường dẫn tối đa 255 ký tự' },
                    {
                      validator: (_, value: string) =>
                        !value || !value.trim() || /^(\/[^/\s].*|https?:\/\/\S+)$/.test(value.trim())
                          ? Promise.resolve()
                          : Promise.reject(new Error('Đường dẫn phải bắt đầu bằng /, http:// hoặc https://')),
                    },
                  ]}
                >
                  <Input
                    prefix={<LinkOutlined className="text-slate-400" />}
                    placeholder="Ví dụ: /articles hoặc /food-diary"
                  />
                </Form.Item>

                <Form.Item
                  name="sendWebSocket"
                  valuePropName="checked"
                  label={
                    <div className="flex items-center gap-1.5">
                      <span className="font-medium text-slate-700 dark:text-slate-300">Phát sóng realtime (WebSocket)</span>
                      <Tooltip title="Gửi thông báo tức thời tới các bệnh nhân đang trực tuyến">
                        <InfoCircleOutlined className="text-slate-400 text-xs" />
                      </Tooltip>
                    </div>
                  }
                >
                  <Switch defaultChecked />
                </Form.Item>
              </div>

              {/* Cột phải: Xem trước giao diện bệnh nhân */}
              <div>
                <div className="text-xs font-semibold uppercase tracking-wider text-slate-500 mb-2 dark:text-slate-400">
                  Xem trước thông báo (Notification Preview)
                </div>
                <div className="p-4 rounded-xl border border-teal-200 bg-teal-50/40 space-y-3 dark:border-teal-800 dark:bg-teal-950/20">
                  <div className="flex items-start gap-3">
                    <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-blue-100 text-blue-600 dark:bg-blue-500/20 dark:text-blue-300">
                      <BellOutlined />
                    </span>
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="font-semibold text-slate-900 text-sm dark:text-white">
                          {previewTitle || 'Tiêu đề thông báo mẫu'}
                        </span>
                        <Tag color="blue">Hệ thống</Tag>
                        <span className="h-2 w-2 rounded-full bg-teal-500" />
                      </div>
                      <p className="mt-1.5 mb-1 text-xs text-slate-700 whitespace-pre-line dark:text-slate-300">
                        {previewMessage || 'Nội dung thông báo sẽ xuất hiện ở đây sau khi người quản trị soạn thảo...'}
                      </p>
                      <span className="text-[11px] text-slate-400 dark:text-slate-500">Vừa xong</span>
                    </div>
                  </div>
                </div>

                <Alert
                  type="info"
                  showIcon
                  className="mt-4! text-xs"
                  title="Lưu ý về quyền riêng tư"
                  description="Bệnh nhân đã tắt mục 'Thông báo hệ thống' trong phần Cài đặt cá nhân sẽ tự động được bỏ qua theo quy định UC0073."
                />
              </div>
            </div>
          </Form>
        </Modal>

        {/* Modal Xem trước thông báo riêng */}
        <Modal
          title="Xem trước giao diện thông báo bệnh nhân nhận được"
          open={previewModalOpen}
          onCancel={() => setPreviewModalOpen(false)}
          footer={[
            <Button key="close" type="primary" onClick={() => setPreviewModalOpen(false)}>
              Đóng xem trước
            </Button>,
          ]}
          centered
        >
          <div className="p-4 rounded-xl border border-teal-200 bg-teal-50/40 space-y-3 mt-2 dark:border-teal-800 dark:bg-teal-950/20">
            <div className="flex items-start gap-3">
              <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-blue-100 text-blue-600 dark:bg-blue-500/20 dark:text-blue-300">
                <BellOutlined />
              </span>
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-semibold text-slate-900 text-sm dark:text-white">
                    {previewTitle || 'Tiêu đề thông báo mẫu'}
                  </span>
                  <Tag color="blue">Hệ thống</Tag>
                </div>
                <p className="mt-1.5 mb-1 text-xs text-slate-700 whitespace-pre-line dark:text-slate-300">
                  {previewMessage || 'Chưa nhập nội dung thông báo...'}
                </p>
                <span className="text-[11px] text-slate-400 dark:text-slate-500">
                  Đối tượng: {targetGroupLabel(watchedTargetGroup)} · Ước tính {estimate?.estimatedRecipients ?? 0} người nhận
                </span>
              </div>
            </div>
          </div>
        </Modal>

        {/* Modal Xem chi tiết broadcast */}
        <Modal
          title="Chi tiết thông báo Broadcast"
          open={detailModalOpen}
          onCancel={() => setDetailModalOpen(false)}
          footer={[
            <Button key="close" onClick={() => setDetailModalOpen(false)}>
              Đóng
            </Button>,
          ]}
          centered
        >
          {selectedItem && (
            <Descriptions bordered column={1} size="small" className="mt-4">
              <Descriptions.Item label="Mã thông báo">#{selectedItem.id}</Descriptions.Item>
              <Descriptions.Item label="Tiêu đề">{selectedItem.title}</Descriptions.Item>
              <Descriptions.Item label="Nội dung">
                <div className="whitespace-pre-line text-slate-800 dark:text-slate-200">{selectedItem.message}</div>
              </Descriptions.Item>
              <Descriptions.Item label="Đối tượng">
                {targetGroupLabel(selectedItem.targetGroup)}
              </Descriptions.Item>
              <Descriptions.Item label="Số người nhận">
                <span className="font-semibold text-emerald-600">
                  {selectedItem.recipientCount} người
                </span>
              </Descriptions.Item>
              <Descriptions.Item label="Liên kết hành động">
                {selectedItem.actionUrl ? (
                  <span className="font-mono text-xs text-blue-600">{selectedItem.actionUrl}</span>
                ) : (
                  <span className="text-slate-400">Không có</span>
                )}
              </Descriptions.Item>
              <Descriptions.Item label="Thời gian gửi">
                {new Intl.DateTimeFormat('vi-VN', {
                  dateStyle: 'full',
                  timeStyle: 'medium',
                }).format(new Date(selectedItem.createdAt))}
              </Descriptions.Item>
            </Descriptions>
          )}
        </Modal>
      </div>
    </CmsAppShell>
  )
}

export default CmsBroadcastPage
