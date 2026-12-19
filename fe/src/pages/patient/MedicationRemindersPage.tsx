import {
  CheckCircleOutlined,
  EditOutlined,
  MedicineBoxOutlined,
  PlusOutlined,
  StopOutlined,
  SyncOutlined,
} from '@ant-design/icons'
import { Alert, Button, Card, Pagination, Popconfirm, Spin, Switch, Table, Tabs, Tag, Typography } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import {
  checkDueMedications,
  confirmMedicationDose,
  createMedicationReminder,
  deleteMedicationReminder,
  listMedicationConfirmations,
  listMedicationReminders,
  updateMedicationReminder,
} from '../../api/medication'
import type {
  MedicationConfirmationDetail,
  MedicationReminder,
  MedicationReminderRequest,
} from '../../api/medication'
import { AppShell } from '../../components/layout/AppShell'
import { MedicationReminderModal } from '../../components/medication/MedicationReminderModal'
import { useInFlightGuard } from '../../hooks/useInFlightGuard'
import { usePagedList } from '../../hooks/usePagedList'
import { formatDateTime } from '../../lib/format'
import { getMedicationStatus, getVietnamClock } from '../../lib/medicationSchedule'
import type { MedicationStatus } from '../../lib/medicationSchedule'
import { usePatientFeedback } from '../../hooks/usePatientFeedback'

const { Title, Text } = Typography

const STATUS_META: Record<MedicationStatus, { label: string; color: string }> = {
  expired: { label: 'Đã hết liệu trình', color: 'default' },
  paused: { label: 'Đã tắt nhắc', color: 'orange' },
  scheduled: { label: 'Chưa bắt đầu', color: 'blue' },
  active: { label: 'Đang theo dõi', color: 'green' },
}

function formatTimeOfDay(time: string): string {
  // "HH:mm:ss" hoac "HH:mm" tuy BE tra - chi can 5 ky tu dau la "HH:mm".
  return time.slice(0, 5)
}

/** Dung chung cho ca handleSubmit (qua modal) lan handleToggleActive (Switch rieng) - tranh
 * 2 noi tu xay dung payload rieng, de sot field khi sau nay them truong moi cho reminder. */
function reminderToRequest(reminder: MedicationReminder): MedicationReminderRequest {
  return {
    medicineName: reminder.medicineName,
    dosage: reminder.dosage,
    timesOfDay: reminder.timesOfDay,
    startDate: reminder.startDate,
    endDate: reminder.endDate,
    instructions: reminder.instructions,
    active: reminder.active,
    version: reminder.version,
  }
}

export default function MedicationRemindersPage() {
  const feedback = usePatientFeedback()
  const [reminders, setReminders] = useState<MedicationReminder[]>([])
  const [loadingReminders, setLoadingReminders] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const [modalOpen, setModalOpen] = useState(false)
  const [editingReminder, setEditingReminder] = useState<MedicationReminder | null>(null)
  const [templateReminder, setTemplateReminder] = useState<MedicationReminder | null>(null)
  const [reminderView, setReminderView] = useState('current')
  const [clock, setClock] = useState(() => getVietnamClock())
  const [saving, setSaving] = useState(false)
  const toggleGuard = useInFlightGuard<number>()
  const confirmGuard = useInFlightGuard<string>()
  const deleteGuard = useInFlightGuard<number>()

  const confirmationsPageSize = 10
  const fetchConfirmations = useCallback(
    (page: number, size: number) => listMedicationConfirmations(page, size),
    [],
  )
  const confirmationsList = usePagedList({
    fetchPage: fetchConfirmations,
    pageSize: confirmationsPageSize,
    loadErrorMessage: 'Không thể tải lịch sử xác nhận đã uống.',
  })

  const [checkingDue, setCheckingDue] = useState(false)

  const reloadReminders = useCallback(() => {
    setLoadingReminders(true)
    setError(null)
    listMedicationReminders()
      .then(setReminders)
      .catch((err: unknown) => setError(err instanceof Error ? err.message : 'Không thể tải danh sách lịch nhắc thuốc.'))
      .finally(() => setLoadingReminders(false))
  }, [])

  useEffect(() => {
    let timer: number
    const tick = () => {
      setClock(getVietnamClock())
      window.clearTimeout(timer)
      timer = window.setTimeout(tick, 60_000 - Date.now() % 60_000)
    }
    timer = window.setTimeout(tick, 60_000 - Date.now() % 60_000)
    window.addEventListener('focus', tick)
    document.addEventListener('visibilitychange', tick)
    return () => {
      window.clearTimeout(timer)
      window.removeEventListener('focus', tick)
      document.removeEventListener('visibilitychange', tick)
    }
  }, [])

  // Refresh today's confirmations when the Vietnam calendar day changes.
  useEffect(() => {
    reloadReminders()
  }, [clock.date, reloadReminders])

  const reloadConfirmations = confirmationsList.reload

  useEffect(() => {
    // Đồng bộ lại danh sách khi có xác nhận uống từ popup thông báo hoặc qua websocket
    const handleSync = () => {
      reloadReminders()
      reloadConfirmations()
    }
    window.addEventListener('gastroai:medication-confirmed', handleSync)
    window.addEventListener('gastroai:notification', handleSync)
    return () => {
      window.removeEventListener('gastroai:medication-confirmed', handleSync)
      window.removeEventListener('gastroai:notification', handleSync)
    }
  }, [reloadReminders, reloadConfirmations])

  async function handleCheckDue() {
    setCheckingDue(true)
    try {
      const res = await checkDueMedications()
      if (res.created > 0) {
        feedback.success(`Đã gửi thông báo nhắc cho ${res.created} liều thuốc đến hạn hôm nay.`)
      } else {
        feedback.info('Tất cả các liều thuốc đến giờ hiện tại đã được nhắc hoặc đã xác nhận.')
      }
      reloadReminders()
    } catch (err) {
      feedback.error(err instanceof Error ? err.message : 'Không thể kiểm tra liều đến giờ.')
    } finally {
      setCheckingDue(false)
    }
  }

  function openCreate() {
    setEditingReminder(null)
    setTemplateReminder(null)
    setModalOpen(true)
  }

  function openEdit(reminder: MedicationReminder) {
    setTemplateReminder(null)
    setEditingReminder(reminder)
    setModalOpen(true)
  }

  function openNewCourse(reminder: MedicationReminder) {
    setEditingReminder(null)
    setTemplateReminder(reminder)
    setModalOpen(true)
  }

  async function handleSubmit(payload: MedicationReminderRequest) {
    if (editingReminder && getMedicationStatus(editingReminder, getVietnamClock().date) === 'expired') {
      feedback.warning('Liệu trình đã kết thúc. Hãy tạo liệu trình mới để giữ nguyên lịch sử cũ.')
      setModalOpen(false)
      reloadReminders()
      return
    }
    setSaving(true)
    try {
      if (editingReminder) {
        await updateMedicationReminder(editingReminder.id, payload)
      } else {
        await createMedicationReminder(payload)
        setReminderView('current')
      }
      setModalOpen(false)
      feedback.success(editingReminder ? 'Đã cập nhật lịch nhắc thuốc.' : templateReminder ? 'Đã tạo liệu trình mới. Lịch sử liệu trình cũ được giữ nguyên.' : 'Đã thêm lịch nhắc thuốc.')
      reloadReminders()
    } catch (err) {
      feedback.error(err instanceof Error ? err.message : 'Không thể lưu lịch nhắc thuốc.')
    } finally {
      setSaving(false)
    }
  }

  async function handleToggleActive(reminder: MedicationReminder, active: boolean) {
    if (getMedicationStatus(reminder, getVietnamClock().date) === 'expired') return
    await toggleGuard.run(reminder.id, async () => {
      try {
        await updateMedicationReminder(reminder.id, { ...reminderToRequest(reminder), active })
        feedback.success(active ? 'Đã bật lịch nhắc thuốc.' : 'Đã tắt lịch nhắc thuốc.')
        reloadReminders()
      } catch (err) {
        feedback.error(err instanceof Error ? err.message : 'Không thể cập nhật trạng thái.')
      }
    })
  }

  async function handleDelete(reminder: MedicationReminder) {
    await deleteGuard.run(reminder.id, async () => {
      try {
        await deleteMedicationReminder(reminder.id, reminder.version)
        feedback.success('Đã xóa lịch nhắc thuốc.')
        reloadReminders()
      } catch (err) {
        feedback.error(err instanceof Error ? err.message : 'Không thể xoá lịch nhắc thuốc.')
      }
    })
  }

  async function handleConfirmDose(reminder: MedicationReminder, scheduledTime: string) {
    if (getMedicationStatus(reminder, getVietnamClock().date) !== 'active') {
      feedback.warning('Lịch thuốc không hoạt động trong ngày hôm nay.')
      reloadReminders()
      return
    }
    const guardKey = `${reminder.id}-${scheduledTime}`
    await confirmGuard.run(guardKey, async () => {
      try {
        await confirmMedicationDose(reminder.id, scheduledTime)
        setReminders((current) => current.map((item) =>
          item.id === reminder.id
            ? { ...item, confirmedTimesToday: [...item.confirmedTimesToday, scheduledTime] }
            : item,
        ))
        feedback.success(`Đã ghi nhận uống ${reminder.medicineName}.`)
        // Chỉ gọi một trong hai: đổi về trang 0 sẽ để useEffect tải lại lịch sử.
        if (confirmationsList.page === 0) confirmationsList.reload()
        else confirmationsList.setPage(0)
      } catch (err) {
        feedback.error(err instanceof Error ? err.message : 'Không thể ghi nhận đã uống thuốc.')
      }
    })
  }

  const reminderColumns: ColumnsType<MedicationReminder> = [
    {
      title: 'Tên thuốc', key: 'medicineName', width: '18%',
      render: (_, record) => {
        const status = STATUS_META[getMedicationStatus(record, clock.date)]
        return <div className="flex flex-col items-start gap-1">
          <Text strong>{record.medicineName}</Text>
          <Tag color={status.color}>{status.label}</Tag>
        </div>
      },
    },
    {
      title: 'Liều lượng', dataIndex: 'dosage', key: 'dosage', width: '10%',
      render: (val: string | null) => val || <Text type="secondary">—</Text>,
    },
    {
      title: 'Giờ nhắc', dataIndex: 'timesOfDay', key: 'timesOfDay', width: '16%',
      render: (times: string[]) => <div className="flex flex-wrap gap-1">{times.map((time) => <Tag key={time}>{formatTimeOfDay(time)}</Tag>)}</div>,
    },
    {
      title: 'Liệu trình / hướng dẫn', key: 'regimen', width: '24%',
      render: (_, record) => (
        <div>
          <div>{record.startDate || record.endDate ? `${record.startDate ?? 'Không giới hạn'} → ${record.endDate ?? 'Không giới hạn'}` : 'Dùng liên tục'}</div>
          {record.instructions && <Text type="secondary">{record.instructions}</Text>}
        </div>
      ),
    },
    {
      title: 'Bật nhắc', key: 'active', width: '10%',
      render: (_, record) => (
        <Switch
          checked={record.active && getMedicationStatus(record, clock.date) !== 'expired'}
          aria-label={`Bật nhắc ${record.medicineName}`}
          loading={toggleGuard.inFlightId === record.id}
          // Chỉ cho phép một thao tác bật/tắt tại một thời điểm. Khoá cả
          // công tắc đang gửi request để tránh click liên tiếp trước khi
          // trạng thái loading của Ant Design kịp cập nhật.
          disabled={getMedicationStatus(record, clock.date) === 'expired' || saving || toggleGuard.inFlightId !== null}
          onChange={(checked) => handleToggleActive(record, checked)}
        />
      ),
    },
    {
      title: 'Thao tác', key: 'actions', width: '22%',
      render: (_, record) => getMedicationStatus(record, clock.date) === 'expired' ? (
        <Button size="small" icon={<PlusOutlined />} onClick={() => openNewCourse(record)}>
          Tạo liệu trình mới
        </Button>
      ) : (
        <div className="flex flex-col items-start gap-1">
          {record.timesOfDay.map((time) => {
            const guardKey = `${record.id}-${time}`
            const confirmed = record.confirmedTimesToday.some((item) => item.slice(0, 5) === time.slice(0, 5))
            return <Button
              key={time}
              size="small"
              icon={<CheckCircleOutlined />}
              loading={confirmGuard.inFlightId === guardKey}
              disabled={getMedicationStatus(record, clock.date) !== 'active' || confirmed || (confirmGuard.inFlightId !== null && confirmGuard.inFlightId !== guardKey)}
              onClick={() => handleConfirmDose(record, time)}
            >
              {confirmed ? `${formatTimeOfDay(time)} đã uống` : `Uống ${formatTimeOfDay(time)}`}
            </Button>
          })}
          <div className="flex gap-1">
            <Button size="small" type="text" aria-label={`Sửa lịch nhắc ${record.medicineName}`} icon={<EditOutlined />} onClick={() => openEdit(record)} />
            <Popconfirm
              title="Tắt lịch nhắc này?"
              description="Lịch sử xác nhận đã uống trước đây vẫn được giữ lại."
              okText="Tắt nhắc"
              cancelText="Huỷ"
              onConfirm={() => handleDelete(record)}
            >
              <Button
                size="small"
                type="text"
                danger
                icon={<StopOutlined />}
                aria-label={`Tắt lịch nhắc ${record.medicineName}`}
                loading={deleteGuard.inFlightId === record.id}
                disabled={deleteGuard.inFlightId !== null && deleteGuard.inFlightId !== record.id}
              />
            </Popconfirm>
          </div>
        </div>
      ),
    },
  ]

  const confirmationColumns: ColumnsType<MedicationConfirmationDetail> = [
    { title: 'Thời điểm xác nhận', dataIndex: 'confirmedAt', key: 'confirmedAt', width: 180, render: formatDateTime },
    { title: 'Thuốc', dataIndex: 'medicineName', key: 'medicineName' },
    { title: 'Liều lúc', dataIndex: 'scheduledTime', key: 'scheduledTime', width: 100, render: formatTimeOfDay },
  ]

  const currentReminders = reminders.filter((reminder) => getMedicationStatus(reminder, clock.date) !== 'expired')
  const endedReminders = reminders.filter((reminder) => getMedicationStatus(reminder, clock.date) === 'expired')

  const dueDosesToday = reminders.flatMap((r) => {
    if (getMedicationStatus(r, clock.date) !== 'active') return []
    return r.timesOfDay
      .filter((t) => t.slice(0, 5) <= clock.time && !r.confirmedTimesToday.some((c) => c.slice(0, 5) === t.slice(0, 5)))
      .map((t) => ({ reminder: r, time: t }))
  })

  return (
    <AppShell>
      <div className="w-full">
        <div className="mb-6">
          <div className="min-w-0">
            <Text type="secondary">Theo dõi sức khỏe</Text>
            <Title level={2} className="mb-1! mt-1!">Nhắc uống thuốc</Title>
            <Text type="secondary">
              Đây là nơi quản lý thuốc có liều cần nhắc: liệu trình, giờ uống, hướng dẫn và xác nhận đã uống. Thêm, sửa hoặc tắt lịch ở đây không thay đổi danh sách thuốc tự khai không cần nhắc trong{' '}
              <Link to="/medical-profile">Hồ sơ bệnh lý</Link>.
            </Text>
          </div>
          <div className="mt-4 flex flex-wrap items-center justify-end gap-2 max-sm:justify-start">
            <Button
              icon={<SyncOutlined spin={checkingDue} />}
              loading={checkingDue}
              onClick={handleCheckDue}
            >
              Kiểm tra giờ uống
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={openCreate}>
              Thêm lịch nhắc
            </Button>
          </div>
        </div>

        {(error || confirmationsList.error) && <Alert type="error" message={error ?? confirmationsList.error} showIcon className="mb-4" closable onClose={() => { setError(null); confirmationsList.setError(null) }} />}

        {dueDosesToday.length > 0 && (
          <div className="mb-6 rounded-2xl border border-amber-300 bg-amber-50/90 p-4 shadow-xs dark:border-amber-700/60 dark:bg-amber-950/40">
            <div className="flex items-start gap-3">
              <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-amber-500/20 text-amber-700 dark:text-amber-300">
                <MedicineBoxOutlined className="text-lg" />
              </span>
              <div className="flex-1">
                <div className="font-semibold text-amber-950 dark:text-amber-100">
                  Bạn có {dueDosesToday.length} liều thuốc đến giờ cần uống hôm nay
                </div>
                <p className="mt-0.5 text-xs text-amber-900/80 dark:text-amber-200/80">
                  Uống thuốc đúng giờ theo chỉ dẫn của bác sĩ và bấm xác nhận bên dưới để hệ thống ghi nhận.
                </p>
                <div className="mt-3 flex flex-wrap gap-2">
                  {dueDosesToday.map(({ reminder, time }) => {
                    const guardKey = `${reminder.id}-${time}`
                    return (
                      <Button
                        key={guardKey}
                        type="primary"
                        size="small"
                        icon={<CheckCircleOutlined />}
                        className="bg-emerald-600 hover:bg-emerald-500 text-white font-medium shadow-xs"
                        loading={confirmGuard.inFlightId === guardKey}
                        disabled={confirmGuard.inFlightId !== null && confirmGuard.inFlightId !== guardKey}
                        onClick={() => handleConfirmDose(reminder, time)}
                      >
                        Uống {reminder.medicineName} ({formatTimeOfDay(time)})
                      </Button>
                    )
                  })}
                </div>
              </div>
            </div>
          </div>
        )}

        <Card className="mb-6! rounded-2xl border-black/5 shadow-sm dark:border-neutral-700! dark:bg-neutral-800!" title="Lịch nhắc thuốc">
          <Tabs
            activeKey={reminderView}
            onChange={setReminderView}
            items={[
              { key: 'current', label: `Hiện tại (${currentReminders.length})` },
              { key: 'ended', label: `Đã kết thúc (${endedReminders.length})` },
            ]}
          />
          <Text type="secondary" className="mb-4 block">
            {reminderView === 'ended'
              ? 'Các liệu trình đã hết hạn được giữ lại để xem thông tin và lịch sử. Bạn có thể tạo liệu trình mới từ thông tin thuốc cũ.'
              : 'Lịch được nhắc đến hết ngày kết thúc theo giờ Việt Nam. Lịch không có ngày kết thúc tiếp tục được nhắc cho đến khi bạn tắt.'}
          </Text>
          <Spin spinning={loadingReminders}>
            <Table<MedicationReminder>
              columns={reminderColumns}
              dataSource={reminderView === 'ended' ? endedReminders : currentReminders}
              rowKey="id"
              size="small"
              tableLayout="fixed"
              scroll={{ x: 1000 }}
              className="[&_.ant-table-thead_th]:overflow-hidden [&_.ant-table-thead_th]:text-ellipsis [&_.ant-table-thead_th]:whitespace-nowrap"
              pagination={false}
              locale={{ emptyText: reminderView === 'ended' ? 'Chưa có liệu trình đã kết thúc' : 'Chưa có lịch nhắc thuốc hiện tại' }}
            />
          </Spin>
        </Card>

        <Card
          className="rounded-2xl border-black/5 shadow-sm dark:border-neutral-700! dark:bg-neutral-800!"
          title="Lịch sử xác nhận đã uống"
          extra={<Tag color="blue">{confirmationsList.totalElements} lần</Tag>}
        >
          <Spin spinning={confirmationsList.loading}>
            <Table<MedicationConfirmationDetail>
              columns={confirmationColumns}
              dataSource={confirmationsList.items}
              rowKey="id"
              size="small"
              tableLayout="fixed"
              className="[&_.ant-table-thead_th]:overflow-hidden [&_.ant-table-thead_th]:text-ellipsis [&_.ant-table-thead_th]:whitespace-nowrap"
              pagination={false}
              locale={{ emptyText: 'Chưa có lần xác nhận nào' }}
            />
          </Spin>
          {confirmationsList.totalElements > confirmationsPageSize && (
            <div className="mt-4 flex justify-end">
              <Pagination
                current={confirmationsList.page + 1}
                pageSize={confirmationsPageSize}
                total={confirmationsList.totalElements}
                onChange={(p) => confirmationsList.setPage(p - 1)}
                showSizeChanger={false}
              />
            </div>
          )}
        </Card>
      </div>

      <MedicationReminderModal
        open={modalOpen}
        reminder={editingReminder}
        templateReminder={templateReminder}
        saving={saving}
        onCancel={() => setModalOpen(false)}
        onSubmit={handleSubmit}
      />
    </AppShell>
  )
}
