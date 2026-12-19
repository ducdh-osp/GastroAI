import {
  BellOutlined,
  BookOutlined,
  MedicineBoxOutlined,
  SafetyCertificateOutlined,
  SaveOutlined,
} from '@ant-design/icons'
import { Alert, Button, Modal, Spin, Switch, Typography } from 'antd'
import { usePatientFeedback } from '../../hooks/usePatientFeedback'
import { useEffect, useState } from 'react'
import {
  getNotificationSettings,
  updateNotificationSettings,
  type NotificationSettings,
} from '../../api/notifications'
import { extractErrorMessage } from '../../lib/errors'

const { Text, Paragraph } = Typography

interface Props {
  open: boolean
  onClose: () => void
}

export function NotificationSettingsModal({ open, onClose }: Props) {
  const message = usePatientFeedback()
  const [loading, setLoading] = useState(false)
  const [saving, setSaving] = useState(false)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [retryCount, setRetryCount] = useState(0)
  const [settings, setSettings] = useState<NotificationSettings>({
    medicationReminderEnabled: true,
    journalReminderEnabled: true,
    systemBroadcastEnabled: true,
    securityAlertEnabled: true,
  })

  useEffect(() => {
    if (!open) return
    let isMounted = true
    setLoading(true)
    setLoadError(null)
    getNotificationSettings()
      .then((res) => {
        if (isMounted) setSettings(res)
      })
      .catch((err) => {
        if (isMounted) setLoadError(extractErrorMessage(err, 'Không thể tải cài đặt thông báo').message)
      })
      .finally(() => {
        if (isMounted) setLoading(false)
      })
    return () => {
      isMounted = false
    }
  }, [open, retryCount])

  const handleSave = async () => {
    if (loading || loadError || saving) return
    setSaving(true)
    try {
      const updated = await updateNotificationSettings({
        medicationReminderEnabled: settings.medicationReminderEnabled,
        journalReminderEnabled: settings.journalReminderEnabled,
        systemBroadcastEnabled: settings.systemBroadcastEnabled,
        securityAlertEnabled: settings.securityAlertEnabled,
      })
      setSettings(updated)
      message.success('Đã lưu cài đặt thông báo thành công')
      onClose()
    } catch (err) {
      message.error(extractErrorMessage(err, 'Không thể cập nhật cài đặt thông báo').message)
    } finally {
      setSaving(false)
    }
  }

  return (
    <Modal
      title={
        <div className="flex items-center gap-2">
          <BellOutlined className="text-teal-600 text-lg" />
          <span className="font-semibold text-base">Cài đặt thông báo cá nhân</span>
        </div>
      }
      open={open}
      onCancel={onClose}
      footer={[
        <Button key="cancel" onClick={onClose} disabled={saving}>
          Hủy
        </Button>,
        <Button
          key="save"
          type="primary"
          icon={<SaveOutlined />}
          loading={saving}
          disabled={loading || !!loadError}
          onClick={handleSave}
          className="bg-teal-600 hover:bg-teal-500"
        >
          Lưu thay đổi
        </Button>,
      ]}
      centered
      destroyOnHidden
    >
      {loading ? (
        <div className="flex flex-col items-center justify-center gap-3 py-12">
          <Spin />
          <Text type="secondary" className="text-xs">Đang tải cài đặt...</Text>
        </div>
      ) : loadError ? (
        <Alert
          type="error"
          title={loadError}
          showIcon
          action={<Button onClick={() => setRetryCount((count) => count + 1)}>Thử lại</Button>}
        />
      ) : (
        <div className="flex flex-col gap-3 py-2">
          <Paragraph type="secondary" className="mb-1! text-xs">
            Tùy chỉnh các loại thông báo và nhắc nhở bạn muốn nhận từ ứng dụng GastroAI. Các thiết lập sẽ có hiệu lực ngay lập tức.
          </Paragraph>

          {/* Nhắc nhở uống thuốc */}
          <div className="flex items-center justify-between gap-4 rounded-xl border border-slate-100 bg-slate-50 p-3 transition-colors hover:border-teal-200 dark:border-white/10 dark:bg-neutral-800/80 dark:hover:border-teal-700">
            <div className="flex min-w-0 items-start gap-3">
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-purple-100 text-lg text-purple-600 dark:bg-purple-950/50 dark:text-purple-300">
                <MedicineBoxOutlined />
              </div>
              <div className="min-w-0">
                <Text strong className="block text-sm text-slate-800 dark:text-white">
                  Nhắc uống thuốc
                </Text>
                <Text type="secondary" className="text-xs">
                  Nhận thông báo nhắc nhở khi đến lịch uống thuốc theo đơn điều trị của bạn.
                </Text>
              </div>
            </div>
            <Switch
              className="shrink-0"
              checked={settings.medicationReminderEnabled}
              onChange={(checked) =>
                setSettings((prev) => ({ ...prev, medicationReminderEnabled: checked }))
              }
            />
          </div>

          {/* Nhắc nhở ghi nhật ký */}
          <div className="flex items-center justify-between gap-4 rounded-xl border border-slate-100 bg-slate-50 p-3 transition-colors hover:border-teal-200 dark:border-white/10 dark:bg-neutral-800/80 dark:hover:border-teal-700">
            <div className="flex min-w-0 items-start gap-3">
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-emerald-100 text-lg text-emerald-600 dark:bg-emerald-950/50 dark:text-emerald-300">
                <BookOutlined />
              </div>
              <div className="min-w-0">
                <Text strong className="block text-sm text-slate-800 dark:text-white">
                  Nhắc ghi nhật ký sức khỏe
                </Text>
                <Text type="secondary" className="text-xs">
                  Nhận lời nhắc ghi nhật ký bữa ăn và theo dõi phân chuẩn Bristol hằng ngày.
                </Text>
              </div>
            </div>
            <Switch
              className="shrink-0"
              checked={settings.journalReminderEnabled}
              onChange={(checked) =>
                setSettings((prev) => ({ ...prev, journalReminderEnabled: checked }))
              }
            />
          </div>

          {/* Thông báo broadcast hệ thống */}
          <div className="flex items-center justify-between gap-4 rounded-xl border border-slate-100 bg-slate-50 p-3 transition-colors hover:border-teal-200 dark:border-white/10 dark:bg-neutral-800/80 dark:hover:border-teal-700">
            <div className="flex min-w-0 items-start gap-3">
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-blue-100 text-lg text-blue-600 dark:bg-blue-950/50 dark:text-blue-300">
                <BellOutlined />
              </div>
              <div className="min-w-0">
                <Text strong className="block text-sm text-slate-800 dark:text-white">
                  Thông báo hệ thống & tin y khoa
                </Text>
                <Text type="secondary" className="text-xs">
                  Nhận các thông báo chung từ quản trị viên, tin tức y khoa và lịch bảo trì hệ thống.
                </Text>
              </div>
            </div>
            <Switch
              className="shrink-0"
              checked={settings.systemBroadcastEnabled}
              onChange={(checked) =>
                setSettings((prev) => ({ ...prev, systemBroadcastEnabled: checked }))
              }
            />
          </div>

          {/* Cảnh báo an toàn & bảo mật */}
          <div className="flex items-center justify-between gap-4 rounded-xl border border-slate-100 bg-slate-50 p-3 transition-colors hover:border-teal-200 dark:border-white/10 dark:bg-neutral-800/80 dark:hover:border-teal-700">
            <div className="flex min-w-0 items-start gap-3">
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-amber-100 text-lg text-amber-600 dark:bg-amber-950/50 dark:text-amber-300">
                <SafetyCertificateOutlined />
              </div>
              <div className="min-w-0">
                <Text strong className="block text-sm text-slate-800 dark:text-white">
                  Cảnh báo an toàn & bảo mật
                </Text>
                <Text type="secondary" className="text-xs">
                  Cảnh báo bảo mật khi phát hiện đăng nhập mới hoặc thay đổi thông tin tài khoản.
                </Text>
              </div>
            </div>
            <Switch
              className="shrink-0"
              checked={settings.securityAlertEnabled}
              onChange={(checked) =>
                setSettings((prev) => ({ ...prev, securityAlertEnabled: checked }))
              }
            />
          </div>
        </div>
      )}
    </Modal>
  )
}
