import { Alert, DatePicker, Form, Input, Modal, Select, Switch } from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import { useEffect, useState } from 'react'
import type { MedicationReminder, MedicationReminderRequest } from '../../api/medication'
import { listCatalogItems } from '../../api/catalogs'
import { getVietnamClock } from '../../lib/medicationSchedule'

interface MedicationReminderModalProps {
  open: boolean
  reminder: MedicationReminder | null
  templateReminder?: MedicationReminder | null
  saving: boolean
  onCancel: () => void
  onSubmit: (payload: MedicationReminderRequest) => void
}

interface MedicationReminderFormValues {
  medicineName: string[]
  dosage: string
  timesOfDay: string[]
  treatmentDates: [Dayjs, Dayjs] | null
  instructions: string
  active: boolean
}

export function MedicationReminderModal({ open, reminder, templateReminder, saving, onCancel, onSubmit }: MedicationReminderModalProps) {
  const [form] = Form.useForm<MedicationReminderFormValues>()
  const [medicineOptions, setMedicineOptions] = useState<{ value: string; label: string }[]>([])
  const [catalogLoadError, setCatalogLoadError] = useState(false)
  const dosage = Form.useWatch('dosage', form)

  useEffect(() => {
    if (!open) return
    const source = reminder ?? templateReminder
    form.resetFields()
    form.setFieldsValue({
      medicineName: source?.medicineName ? [source.medicineName] : [],
      dosage: source?.dosage ?? '',
      // BE co the tra "HH:mm" hoac "HH:mm:ss" tuy LocalTime co giay hay khong - thu ca 2.
      timesOfDay: source ? source.timesOfDay.map((time) => time.slice(0, 5)) : ['08:00'],
      treatmentDates: reminder?.startDate && reminder?.endDate
        ? [dayjs(reminder.startDate), dayjs(reminder.endDate)]
        : null,
      instructions: source?.instructions ?? '',
      active: reminder?.active ?? true,
    })
  }, [open, reminder, templateReminder, form])

  useEffect(() => {
    if (!open) return
    let cancelled = false
    listCatalogItems('MEDICATION')
      .then((items) => {
        if (cancelled) return
        setMedicineOptions(items.map(({ name }) => ({ value: name, label: name })))
        setCatalogLoadError(false)
      })
      .catch(() => { if (!cancelled) setCatalogLoadError(true) })
    return () => { cancelled = true }
  }, [open])

  async function handleOk() {
    // Ant Design displays validation errors beside the fields.
    const values = await form.validateFields().catch(() => null)
    if (!values) return
    onSubmit({
      medicineName: values.medicineName?.[0]?.trim() ?? '',
      dosage: values.dosage || null,
      timesOfDay: values.timesOfDay.map((time) => `${time}:00`),
      startDate: values.treatmentDates?.[0].format('YYYY-MM-DD') ?? null,
      endDate: values.treatmentDates?.[1].format('YYYY-MM-DD') ?? null,
      instructions: values.instructions || null,
      active: values.active,
      version: reminder?.version ?? null,
    })
  }

  return (
    <Modal
      title={reminder ? 'Sửa lịch nhắc thuốc' : templateReminder ? 'Tạo liệu trình mới' : 'Thêm lịch nhắc thuốc'}
      open={open}
      onCancel={onCancel}
      onOk={handleOk}
      confirmLoading={saving}
      okText={reminder ? 'Lưu thay đổi' : templateReminder ? 'Tạo liệu trình' : 'Thêm'}
      cancelText="Huỷ"
    >
      <Form<MedicationReminderFormValues> form={form} layout="vertical" className="mt-4">
        <Alert
          className="mb-4"
          type="info"
          showIcon
          message={templateReminder ? 'Kiểm tra thông tin và chọn thời gian điều trị mới' : 'Chỉ tạo lịch cho thuốc/liều cần được nhắc'}
          description={templateReminder
            ? 'Thông tin thuốc được điền sẵn từ liệu trình cũ. Liệu trình mới chỉ được tạo khi bạn bấm Tạo liệu trình; lịch sử cũ vẫn được giữ nguyên.'
            : 'Lịch này được quản lý độc lập với danh sách thuốc không cần lịch nhắc trong Hồ sơ bệnh lý.'}
        />
        {catalogLoadError && <Alert className="mb-4" type="warning" showIcon message="Không tải được danh mục thuốc; bạn vẫn có thể tự nhập tên thuốc." />}
        <Form.Item label="Tên thuốc" name="medicineName" rules={[{ validator: async (_, names: string[] | undefined) => {
          const name = names?.[0]?.trim() ?? ''
          if (!name) throw new Error('Nhập tên thuốc')
          if (name.length > 200) throw new Error('Tên thuốc tối đa 200 ký tự')
        } }]}>
          <Select mode="tags" maxCount={1} options={medicineOptions} placeholder="Chọn hoặc nhập tên thuốc" className="w-full" />
        </Form.Item>
        <Form.Item label="Liều lượng" name="dosage" rules={[{ max: 200, message: 'Liều lượng tối đa 200 ký tự' }]}>
          <Input maxLength={200} showCount placeholder="Vd: 20mg, 1 viên" />
        </Form.Item>
        {reminder && dosage !== undefined && dosage.trim() !== (reminder.dosage ?? '').trim() && (
          <Alert className="mb-4" type="warning" showIcon message="Hãy trao đổi với bác sĩ trước khi tự thay đổi liều dùng." />
        )}
        <Form.Item label="Các giờ uống trong ngày" name="timesOfDay" rules={[{ required: true, message: 'Chọn ít nhất một giờ nhắc' }]}>
          <Select mode="multiple" className="w-full" options={Array.from({ length: 96 }, (_, index) => {
            const hour = Math.floor(index / 4).toString().padStart(2, '0')
            const minute = ((index % 4) * 15).toString().padStart(2, '0')
            const value = `${hour}:${minute}`
            return { value, label: value }
          })} maxTagCount="responsive" />
        </Form.Item>
        <Form.Item label="Thời gian điều trị" name="treatmentDates" rules={templateReminder ? [
          { required: true, message: 'Chọn thời gian cho liệu trình mới' },
          { validator: async (_, dates: [Dayjs, Dayjs] | null) => {
            if (dates?.[0] && dates[0].format('YYYY-MM-DD') < getVietnamClock().date) {
              throw new Error('Liệu trình mới phải bắt đầu từ hôm nay trở đi')
            }
          } },
        ] : []}>
          <DatePicker.RangePicker
            className="w-full"
            format="DD/MM/YYYY"
            disabledDate={templateReminder ? (date) => date.format('YYYY-MM-DD') < getVietnamClock().date : undefined}
          />
        </Form.Item>
        <Form.Item label="Hướng dẫn dùng thuốc" name="instructions" rules={[{ max: 1000, message: 'Hướng dẫn tối đa 1000 ký tự' }]}>
          <Input.TextArea rows={2} maxLength={1000} showCount placeholder="Vd: uống trước ăn sáng 30 phút" />
        </Form.Item>
        <Form.Item label="Đang bật nhắc" name="active" valuePropName="checked">
          <Switch />
        </Form.Item>
      </Form>
    </Modal>
  )
}
