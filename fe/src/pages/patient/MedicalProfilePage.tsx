import { Alert, Button, Card, DatePicker, Form, Input, InputNumber, Select, Spin, Typography } from 'antd'
import { usePatientFeedback } from '../../hooks/usePatientFeedback'
import { LoadingOutlined } from '@ant-design/icons'
import dayjs, { type Dayjs } from 'dayjs'
import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { getMedicalProfile, updateMedicalProfile } from '../../api/medicalProfile'
import type { Gender } from '../../api/medicalProfile'
import { listCatalogItems } from '../../api/catalogs'
import { AppShell } from '../../components/layout/AppShell'
import { HealthReportButton } from '../../components/healthReport/HealthReportButton'

const { Title, Text } = Typography
const SAVE_NOTIFICATION_KEY = 'medical-profile-save'
const CONTACT_FIELDS = ['emergencyContactName', 'emergencyContactPhone', 'emergencyContactRelationship'] as const

const GENDER_OPTIONS: { value: Gender; label: string }[] = [
  { value: 'MALE', label: 'Nam' },
  { value: 'FEMALE', label: 'Nữ' },
  { value: 'OTHER', label: 'Khác' },
]

interface MedicalProfileFormValues {
  dateOfBirth: Dayjs | null
  gender: Gender | null
  heightCm: number | null
  weightKg: number | null
  medicalHistory: string
  allergies: string
  chronicConditions: string[]
  pastSurgeries: string
  currentMedications: string[]
  dietaryRestrictions: string
  emergencyContactName: string
  emergencyContactPhone: string
  emergencyContactRelationship: string
}

function listToText(items: string[]): string {
  return items.join('\n')
}

function textToList(value: string | null | undefined): string[] {
  return (value ?? '')
    .split(/[\n,]/)
    .map((item) => item.trim())
    .filter(Boolean)
}

function formatUpdatedAt(iso: string): string {
  return new Intl.DateTimeFormat('vi-VN', {
    day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit',
  }).format(new Date(iso))
}

export default function MedicalProfilePage() {
  const notification = usePatientFeedback()
  const [form] = Form.useForm<MedicalProfileFormValues>()
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [exists, setExists] = useState(false)
  const [version, setVersion] = useState<number | null>(null)
  const [updatedAt, setUpdatedAt] = useState<string | null>(null)
  const [conditionOptions, setConditionOptions] = useState<{ value: string; label: string }[]>([])
  const [medicationOptions, setMedicationOptions] = useState<{ value: string; label: string }[]>([])
  const [catalogLoadError, setCatalogLoadError] = useState(false)
  const loadSequence = useRef(0)
  const completeContactRule = {
    validator: (_: unknown, value: string | undefined) => {
      const hasContact = CONTACT_FIELDS.some((name) => form.getFieldValue(name)?.trim())
      return hasContact && !value?.trim()
        ? Promise.reject(new Error('Vui lòng điền đủ thông tin liên hệ khẩn cấp hoặc để trống cả ba trường.'))
        : Promise.resolve()
    },
  }

  const loadProfile = useCallback(() => {
    const sequence = ++loadSequence.current
    return getMedicalProfile()
      .then((profile) => {
        if (sequence !== loadSequence.current) return
        form.setFieldsValue({
          dateOfBirth: profile.dateOfBirth ? dayjs(profile.dateOfBirth) : null,
          gender: profile.gender,
          heightCm: profile.heightCm,
          weightKg: profile.weightKg,
          medicalHistory: profile.medicalHistory ?? '',
          allergies: listToText(profile.allergies),
          chronicConditions: profile.chronicConditions,
          pastSurgeries: listToText(profile.pastSurgeries),
          currentMedications: profile.currentMedications,
          dietaryRestrictions: listToText(profile.dietaryRestrictions),
          emergencyContactName: profile.emergencyContactName ?? '',
          emergencyContactPhone: profile.emergencyContactPhone ?? '',
          emergencyContactRelationship: profile.emergencyContactRelationship ?? '',
        })
        setExists(profile.exists)
        setVersion(profile.version)
        setUpdatedAt(profile.updatedAt)
      })
      .catch((err: unknown) => {
        if (sequence !== loadSequence.current) return
        setLoadError(err instanceof Error ? err.message : 'Không thể tải hồ sơ bệnh lý.')
      })
      .finally(() => {
        if (sequence === loadSequence.current) setLoading(false)
      })
  }, [form])

  useEffect(() => {
    void loadProfile()
    return () => { loadSequence.current += 1 }
  }, [loadProfile])

  useEffect(() => {
    let cancelled = false
    Promise.all([listCatalogItems('CONDITION'), listCatalogItems('MEDICATION')])
      .then(([conditions, medications]) => {
        if (cancelled) return
        setConditionOptions(conditions.map(({ name }) => ({ value: name, label: name })))
        setMedicationOptions(medications.map(({ name }) => ({ value: name, label: name })))
      })
      .catch(() => { if (!cancelled) setCatalogLoadError(true) })
    return () => { cancelled = true }
  }, [])

  function retryLoad() {
    setLoading(true)
    setLoadError(null)
    void loadProfile()
  }

  async function onFinish(values: MedicalProfileFormValues) {
    const contactName = values.emergencyContactName?.trim() ?? ''
    const contactPhone = values.emergencyContactPhone?.trim() ?? ''
    const contactRelationship = values.emergencyContactRelationship?.trim() ?? ''
    notification.destroy(SAVE_NOTIFICATION_KEY)
    setSaving(true)
    try {
      const profile = await updateMedicalProfile({
        version,
        dateOfBirth: values.dateOfBirth ? values.dateOfBirth.format('YYYY-MM-DD') : null,
        gender: values.gender ?? null,
        heightCm: values.heightCm ?? null,
        weightKg: values.weightKg ?? null,
        medicalHistory: values.medicalHistory ?? '',
        allergies: textToList(values.allergies),
        chronicConditions: values.chronicConditions ?? [],
        pastSurgeries: textToList(values.pastSurgeries),
        currentMedications: values.currentMedications ?? [],
        dietaryRestrictions: textToList(values.dietaryRestrictions),
        emergencyContactName: contactName || null,
        emergencyContactPhone: contactPhone || null,
        emergencyContactRelationship: contactRelationship || null,
      })
      setExists(profile.exists)
      setVersion(profile.version)
      setUpdatedAt(profile.updatedAt)
      notification.success('Đã lưu hồ sơ bệnh lý.', 3, {
        key: SAVE_NOTIFICATION_KEY,
      })
    } catch (err) {
      const title = 'Không thể lưu hồ sơ bệnh lý.'
      notification.error(title, 6, {
        key: SAVE_NOTIFICATION_KEY,
        description: err instanceof Error && err.message !== title ? err.message : undefined,
      })
    } finally {
      setSaving(false)
    }
  }

  return (
    <AppShell fixedViewport>
      <div className="h-full w-full overflow-y-auto overscroll-contain pr-2">
        <div className="mb-6 flex flex-wrap items-start justify-between gap-3">
          <div className="min-w-0 flex-1">
            <Text type="secondary">Thông tin sức khỏe</Text>
            <Title level={2} className="mb-1! mt-1!">Hồ sơ bệnh lý cá nhân</Title>
            <Text type="secondary">
              Khai báo thông tin cơ bản, tiền sử bệnh, dị ứng và thuốc không cần lịch nhắc để trợ lý AI tham khảo trong tương lai. Đây là thông tin tham khảo, không thay thế chẩn đoán y tế.
            </Text>
          </div>
          <HealthReportButton />
        </div>

        <Card className="rounded-2xl border-black/5 shadow-sm dark:border-neutral-700! dark:bg-neutral-800!">
          {loading ? (
            <div className="flex justify-center py-12">
              <Spin indicator={<LoadingOutlined className="text-teal-600 text-xl" spin />} />
            </div>
          ) : loadError ? (
            <Alert
              type="error"
              message={loadError}
              description="Hồ sơ sẽ không được mở để chỉnh sửa cho tới khi tải thành công."
              showIcon
              action={<Button size="small" onClick={retryLoad}>Thử lại</Button>}
            />
          ) : (
            <>
              {catalogLoadError && <Alert type="warning" message="Không tải được danh mục gợi ý; bạn vẫn có thể tự nhập nội dung." showIcon className="mb-4" />}
              {exists && updatedAt && (
                <Text type="secondary" className="mb-4 block text-xs">
                  Cập nhật lần cuối: {formatUpdatedAt(updatedAt)}
                </Text>
              )}
              <Form<MedicalProfileFormValues> form={form} layout="vertical" onFinish={onFinish} disabled={saving} scrollToFirstError>
                <div className="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
                  <Form.Item label="Ngày sinh" name="dateOfBirth">
                    <DatePicker
                      className="w-full"
                      format="DD/MM/YYYY"
                      placeholder="Chọn ngày sinh"
                      disabledDate={(d) => !d.isBefore(dayjs(), 'day')}
                    />
                  </Form.Item>
                  <Form.Item label="Giới tính" name="gender">
                    <Select allowClear placeholder="Chọn giới tính" options={GENDER_OPTIONS} />
                  </Form.Item>
                  <Form.Item label="Chiều cao (cm)" name="heightCm" rules={[{
                    validator: (_, value) => value == null || /^\d+(\.\d{1,2})?$/.test(String(value))
                      ? Promise.resolve() : Promise.reject(new Error('Chiều cao tối đa 2 chữ số thập phân')),
                  }]}>
                    <InputNumber className="w-full" min={30} max={300} step={0.1} placeholder="Vd: 170.5" />
                  </Form.Item>
                  <Form.Item label="Cân nặng (kg)" name="weightKg" rules={[{
                    validator: (_, value) => value == null || /^\d+(\.\d{1,2})?$/.test(String(value))
                      ? Promise.resolve() : Promise.reject(new Error('Cân nặng tối đa 2 chữ số thập phân')),
                  }]}>
                    <InputNumber className="w-full" min={1} max={500} step={0.1} placeholder="Vd: 67.5" />
                  </Form.Item>
                </div>

                <Form.Item label="Bệnh nền đang mắc" name="chronicConditions">
                  <Select mode="tags" tokenSeparators={[',']} options={conditionOptions} placeholder="Chọn hoặc nhập bệnh lý" className="w-full" />
                </Form.Item>
                <Form.Item label="Tiền sử phẫu thuật" name="pastSurgeries">
                  <Input.TextArea rows={2} placeholder="Nhập các lần phẫu thuật, mỗi mục một dòng hoặc ngăn cách bằng dấu phẩy" />
                </Form.Item>
                <Form.Item label="Dị ứng" name="allergies">
                  <Input.TextArea rows={2} placeholder="Nhập các dị ứng, mỗi mục một dòng hoặc ngăn cách bằng dấu phẩy" />
                </Form.Item>
                <Form.Item
                  label="Thuốc không cần lịch nhắc (tự khai)"
                  name="currentMedications"
                  extra={
                    <div className="pt-2">
                      Chỉ nhập thuốc không cần nhắc trong ứng dụng, ví dụ thuốc dùng một lần hoặc không thường xuyên. Mục này độc lập, không tự tạo/cập nhật/tắt lịch nhắc. Với thuốc có liều cần nhắc, hãy quản lý tại{' '}
                      <Link to="/medications">Nhắc uống thuốc</Link>.
                    </div>
                  }
                >
                  <Select mode="tags" tokenSeparators={[',']} options={medicationOptions} placeholder="Chọn hoặc nhập thuốc" className="w-full" />
                </Form.Item>
                <Form.Item label="Chế độ ăn đặc biệt / không dung nạp" name="dietaryRestrictions">
                  <Input.TextArea rows={2} placeholder="Vd: không dung nạp lactose, ăn chay..." />
                </Form.Item>
                <Form.Item label="Ghi chú thêm về tiền sử bệnh" name="medicalHistory">
                  <Input.TextArea rows={3} placeholder="Thông tin khác chưa có mục riêng ở trên" />
                </Form.Item>

                <div className="mb-4 rounded-xl border border-amber-200 bg-amber-50/70 p-4 dark:border-amber-900 dark:bg-amber-950/20">
                  <Text strong className="block">Liên hệ khẩn cấp</Text>
                  <Text type="secondary" className="mb-4 block text-sm">
                    Chỉ dùng khi hệ thống phát hiện dấu hiệu nguy hiểm mà không liên lạc được trực tiếp với bạn. Bạn có thể để trống mục này.
                  </Text>
                  <div className="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
                    <Form.Item label="Họ tên người liên hệ" name="emergencyContactName" dependencies={['emergencyContactPhone', 'emergencyContactRelationship']} rules={[completeContactRule, { max: 150, message: 'Họ tên tối đa 150 ký tự' }]}>
                      <Input maxLength={150} autoComplete="off" placeholder="Họ tên người thân" />
                    </Form.Item>
                    <Form.Item label="Số điện thoại" name="emergencyContactPhone" dependencies={['emergencyContactName', 'emergencyContactRelationship']} rules={[completeContactRule, { pattern: /^\+?\d{9,15}$/, message: 'Nhập 9–15 chữ số, có thể bắt đầu bằng +' }]}>
                      <Input maxLength={16} inputMode="tel" autoComplete="off" placeholder="Ví dụ: 0901234567 hoặc +84901234567" />
                    </Form.Item>
                    <Form.Item label="Mối quan hệ với bạn" name="emergencyContactRelationship" dependencies={['emergencyContactName', 'emergencyContactPhone']} rules={[completeContactRule, { max: 80, message: 'Mối quan hệ tối đa 80 ký tự' }]}>
                      <Input maxLength={80} autoComplete="off" placeholder="Ví dụ: Vợ/chồng, cha/mẹ" />
                    </Form.Item>
                  </div>
                </div>

                <Button type="primary" htmlType="submit" loading={saving}>
                  {exists ? 'Cập nhật hồ sơ' : 'Tạo hồ sơ bệnh lý'}
                </Button>
              </Form>
            </>
          )}
        </Card>
      </div>
    </AppShell>
  )
}
