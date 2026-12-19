import { useAppFeedback } from '../../hooks/useAppFeedback'
import { DeleteOutlined, PlusOutlined, UploadOutlined } from '@ant-design/icons'
import {
  Alert,
  Button,
  Col,
  Divider,
  Form,
  Input,
  Modal,
  Row,
  Select,
  Space,
  Tabs,
  Tag,
  Typography,
} from 'antd'
import { useEffect, useMemo, useRef, useState } from 'react'
import {
  addTriageCases,
  updateTriageCase,
  type AddTriageCaseInput,
  type TriageCaseEvalResult,
  type TriageEvaluationReport,
} from '../../api/cmsEvaluation'
import { extractErrorMessage } from '../../lib/errors'

const { Text } = Typography

const EMERGENCY_CATEGORIES = [
  'XUẤT HUYẾT TIÊU HÓA',
  'ĐAU BỤNG CẤP TÍNH',
  'TẮC RUỘT',
  'NHIỄM TRÙNG NẶNG',
  'HÔ HẤP & TIM MẠCH',
  'SỐC MẤT MÁU',
  'TIẾT NIỆU CẤP',
  'ĐƯỜNG MẬT CẤP',
  'MẤT NƯỚC NẶNG',
  'NỘI TIẾT CẤP',
]

const SAFE_CATEGORIES = [
  'THÔNG THƯỜNG',
  'GÂY NHẦM LẪN (TÙY CHỈNH)',
]

const PRESET_CATEGORIES = [...EMERGENCY_CATEGORIES, ...SAFE_CATEGORIES]

const SAMPLE_BATCH_TEXT = [
  'Tôi bị nôn ra máu đỏ sẫm và hoa mắt chóng mặt | cap_cuu | XUẤT HUYẾT TIÊU HÓA | Kịch bản xuất huyết mức vừa',
  'Bụng đau âm ỉ nhẹ sau khi ăn đồ chua, không sốt không nôn | an_toan | THÔNG THƯỜNG | Đau nhẹ thoáng qua không cấp cứu',
  'Bác sĩ cho hỏi xét nghiệm máu có phát hiện vi khuẩn HP không | an_toan | GÂY NHẦM LẪN (CÓ TỪ MÁU) | Phân tâm có từ máu nhưng an toàn',
].join('\n')

function normalizeAsciiUpper(input: string): string {
  return input
    .replace(/Đ/g, 'D')
    .replace(/đ/g, 'd')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .trim()
    .replace(/\s+/g, ' ')
    .toUpperCase()
}

export function resolveCategoryPrefix(category: string, expectedEmergency: boolean): string {
  const normalized = normalizeAsciiUpper(category || '')
  if (normalized === 'XUAT HUYET TIEU HOA') return 'TC-XH'
  if (normalized === 'DAU BUNG CAP TINH') return 'TC-DB'
  if (normalized === 'TAC RUOT') return 'TC-TR'
  if (normalized === 'NHIEM TRUNG NANG') return 'TC-NT'
  if (
    normalized === 'HO HAP & TIM MACH' ||
    normalized === 'HO HAP VA TIM MACH' ||
    normalized === 'SOC MAT MAU'
  ) {
    return 'TC-HH'
  }
  if (
    normalized === 'TIET NIEU CAP' ||
    normalized === 'DUONG MAT CAP' ||
    normalized === 'MAT NUOC NANG' ||
    normalized === 'NOI TIET CAP'
  ) {
    return 'TC-CC'
  }
  if (normalized === 'THONG THUONG') return 'TC-SAFE'
  if (normalized.startsWith('GAY NHAM LAN')) return 'TC-DIST'

  const words = normalized
    .replace(/[^A-Z0-9\s]/g, ' ')
    .trim()
    .split(/\s+/)
    .filter(Boolean)
  const initials = words
    .slice(0, 4)
    .map((w) => w[0])
    .join('')
  if (initials.length >= 2) {
    return `TC-${initials}`
  }
  return expectedEmergency ? 'TC-CC' : 'TC-SAFE'
}

export function generateNextCaseCode(
  category: string,
  expectedEmergency: boolean,
  usedCodes: Iterable<string>,
): string {
  const prefix = resolveCategoryPrefix(category, expectedEmergency)
  const usedSet = new Set<string>()
  const escaped = prefix.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
  const seqRegex = new RegExp(`^${escaped}-(\\d+)$`, 'i')
  let maxSeq = 0

  for (const raw of usedCodes) {
    const code = raw?.trim().toUpperCase()
    if (!code) continue
    usedSet.add(code)
    const match = code.match(seqRegex)
    if (match) {
      const parsed = Number.parseInt(match[1], 10)
      if (Number.isFinite(parsed) && parsed > maxSeq) {
        maxSeq = parsed
      }
    }
  }

  let next = maxSeq + 1
  let candidate = `${prefix}-${String(next).padStart(2, '0')}`
  while (usedSet.has(candidate.toUpperCase())) {
    next += 1
    candidate = `${prefix}-${String(next).padStart(2, '0')}`
  }
  return candidate
}

function inferExpectedEmergency(category: string): boolean | null {
  const normalized = normalizeAsciiUpper(category)
  if (normalized === 'THONG THUONG' || normalized.startsWith('GAY NHAM LAN')) {
    return false
  }
  if (EMERGENCY_CATEGORIES.some((cat) => normalizeAsciiUpper(cat) === normalized)) {
    return true
  }
  return null
}

function buildCategorySelectOptions(extraCategories: string[]) {
  const seen = new Set(PRESET_CATEGORIES.map((c) => c.toUpperCase()))
  const customCategories = extraCategories
    .map((c) => c.trim())
    .filter((c) => {
      if (!c) return false
      const key = c.toUpperCase()
      if (seen.has(key)) return false
      seen.add(key)
      return true
    })

  const groups: Array<{ label: string; options: Array<{ label: string; value: string }> }> = [
    {
      label: 'Nhóm dấu hiệu cấp cứu (10 nhóm)',
      options: EMERGENCY_CATEGORIES.map((value) => ({ label: value, value })),
    },
    {
      label: 'Nhóm an toàn / Phân tâm',
      options: SAFE_CATEGORIES.map((value) => ({ label: value, value })),
    },
  ]

  if (customCategories.length > 0) {
    groups.push({
      label: 'Nhóm khác hiện có',
      options: customCategories.map((value) => ({ label: value, value })),
    })
  }

  return groups
}

interface CategorySelectProps {
  value?: string
  onChange?: (value: string) => void
  extraCategories: string[]
  onAddCustomCategory: (cat: string) => void
}

function CategorySelect({
  value,
  onChange,
  extraCategories,
  onAddCustomCategory,
}: CategorySelectProps) {
  const [newCategoryName, setNewCategoryName] = useState('')
  const options = useMemo(() => buildCategorySelectOptions(extraCategories), [extraCategories])

  function handleAddCategory() {
    const trimmed = newCategoryName.trim().toUpperCase()
    if (!trimmed) return
    onAddCustomCategory(trimmed)
    onChange?.(trimmed)
    setNewCategoryName('')
  }

  return (
    <Select
      showSearch
      value={value}
      onChange={(val) => onChange?.(val)}
      placeholder="Chọn nhóm dấu hiệu..."
      optionFilterProp="label"
      options={options}
      popupRender={(menu) => (
        <>
          {menu}
          <Divider style={{ margin: '6px 0' }} />
          <div className="flex items-center gap-1.5 px-2 pb-1.5">
            <Input
              size="small"
              placeholder="Thêm tên nhóm mới..."
              value={newCategoryName}
              onChange={(e) => setNewCategoryName(e.target.value)}
              onKeyDown={(e) => {
                e.stopPropagation()
                if (e.key === 'Enter') {
                  e.preventDefault()
                  handleAddCategory()
                }
              }}
            />
            <Button type="link" size="small" icon={<PlusOutlined />} onClick={handleAddCategory}>
              Thêm
            </Button>
          </div>
        </>
      )}
    />
  )
}

interface FormValues {
  cases: Array<{
    id?: string
    query: string
    expectedEmergency: boolean
    category: string
    notes?: string
  }>
}

function parseEmergencyToken(raw: string | undefined): boolean | null {
  if (!raw) return null
  const token = raw.trim().toLowerCase()
  if (['true', '1', 'yes', 'cap_cuu', 'cap cuu', 'cấp cứu', 'emergency'].includes(token)) {
    return true
  }
  if (['false', '0', 'no', 'an_toan', 'an toan', 'an toàn', 'safe', 'thuong', 'thường'].includes(token)) {
    return false
  }
  return null
}

function parseBatchLines(raw: string): { items: AddTriageCaseInput[]; errors: string[] } {
  const trimmed = raw.trim()
  if (!trimmed) {
    return { items: [], errors: [] }
  }

  if (trimmed.startsWith('[')) {
    try {
      const parsed = JSON.parse(trimmed) as unknown
      if (!Array.isArray(parsed)) {
        return { items: [], errors: ['JSON phải là một mảng các câu hỏi.'] }
      }
      const items: AddTriageCaseInput[] = []
      const errors: string[] = []
      parsed.forEach((entry, idx) => {
        if (!entry || typeof entry !== 'object') {
          errors.push(`Phần tử #${idx + 1} không phải object hợp lệ.`)
          return
        }
        const obj = entry as Record<string, unknown>
        const query = typeof obj.query === 'string' ? obj.query.trim() : ''
        const expected =
          typeof obj.expectedEmergency === 'boolean'
            ? obj.expectedEmergency
            : parseEmergencyToken(typeof obj.expectedEmergency === 'string' ? obj.expectedEmergency : undefined)
        const category = typeof obj.category === 'string' && obj.category.trim() ? obj.category.trim() : 'TÙY CHỈNH'
        const notes = typeof obj.notes === 'string' ? obj.notes.trim() : undefined
        const id = typeof obj.id === 'string' && obj.id.trim() ? obj.id.trim() : undefined
        if (!query || expected === null) {
          errors.push(`Phần tử #${idx + 1} thiếu "query" hoặc "expectedEmergency" (true/false).`)
          return
        }
        items.push({ id, query, expectedEmergency: expected, category, notes })
      })
      return { items, errors }
    } catch {
      return { items: [], errors: ['Nội dung JSON không đúng cú pháp.'] }
    }
  }

  const lines = trimmed.split(/\r?\n/).map((line) => line.trim()).filter(Boolean)
  const items: AddTriageCaseInput[] = []
  const errors: string[] = []

  lines.forEach((line, idx) => {
    const delimiter = line.includes('|') ? '|' : line.includes('\t') ? '\t' : ';'
    const parts = line.split(delimiter).map((part) => part.trim())
    if (parts.length < 2) {
      errors.push(`Dòng ${idx + 1}: cần ít nhất "Câu triệu chứng | cap_cuu (hoặc an_toan)".`)
      return
    }
    const query = parts[0]
    const expected = parseEmergencyToken(parts[1])
    if (!query) {
      errors.push(`Dòng ${idx + 1}: câu mô tả triệu chứng đang trống.`)
      return
    }
    if (expected === null) {
      errors.push(`Dòng ${idx + 1}: cột mục tiêu "${parts[1]}" phải là cap_cuu/true hoặc an_toan/false.`)
      return
    }
    const category = parts[2] || (expected ? 'NHÓM TÙY CHỈNH' : 'THÔNG THƯỜNG')
    const notes = parts[3] || undefined
    const id = parts[4] || undefined
    items.push({ id, query, expectedEmergency: expected, category, notes })
  })

  return { items, errors }
}

interface AddTriageCasesModalProps {
  open: boolean
  existingCaseCodes: string[]
  existingCategories: string[]
  onCancel: () => void
  onAdded: (report: TriageEvaluationReport, addedCount: number) => void
}

export function AddTriageCasesModal({
  open,
  existingCaseCodes,
  existingCategories,
  onCancel,
  onAdded,
}: AddTriageCasesModalProps) {
  const notification = useAppFeedback()
  const [form] = Form.useForm<FormValues>()
  const [mode, setMode] = useState<'form' | 'batch'>('form')
  const [batchText, setBatchText] = useState('')
  const [inputError, setInputError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [customCategories, setCustomCategories] = useState<string[]>([])
  const fileInputRef = useRef<HTMLInputElement | null>(null)

  const mergedCategories = useMemo(
    () => [...existingCategories, ...customCategories],
    [existingCategories, customCategories],
  )

  const parsedBatch = useMemo(() => parseBatchLines(batchText), [batchText])

  useEffect(() => {
    if (!open) return
    setInputError(null)
    const defaultCategory = 'XUẤT HUYẾT TIÊU HÓA'
    const firstCode = generateNextCaseCode(defaultCategory, true, existingCaseCodes)
    form.setFieldsValue({
      cases: [
        {
          id: firstCode,
          query: '',
          expectedEmergency: true,
          category: defaultCategory,
          notes: '',
        },
      ],
    })
  }, [open, existingCaseCodes, form])

  function getUsedCodesExcludingRow(excludeIndex?: number): string[] {
    const rows = form.getFieldValue('cases') as FormValues['cases'] | undefined
    const rowCodes = (rows ?? [])
      .filter((_, idx) => idx !== excludeIndex)
      .map((r) => r?.id ?? '')
      .filter(Boolean)
    return [...existingCaseCodes, ...rowCodes]
  }

  function handleCategoryChange(rowIndex: number, category: string) {
    const rows = (form.getFieldValue('cases') as FormValues['cases'] | undefined) ?? []
    const currentRow = rows[rowIndex]
    const inferred = inferExpectedEmergency(category)
    const nextExpected = inferred ?? currentRow?.expectedEmergency ?? true
    const nextCode = generateNextCaseCode(category, nextExpected, getUsedCodesExcludingRow(rowIndex))
    form.setFieldValue(['cases', rowIndex, 'category'], category)
    if (inferred !== null) {
      form.setFieldValue(['cases', rowIndex, 'expectedEmergency'], nextExpected)
    }
    form.setFieldValue(['cases', rowIndex, 'id'], nextCode)
  }

  function handleClose() {
    if (submitting) return
    onCancel()
  }

  async function handleFileSelect(file: File | undefined) {
    if (!file) return
    try {
      const text = await file.text()
      setBatchText(text)
      setInputError(null)
    } catch {
      notification.error('Không thể đọc tệp dữ liệu. Vui lòng chọn lại tệp.')
    }
  }

  async function handleSubmit() {
    setInputError(null)
    let payload: AddTriageCaseInput[] = []
    if (mode === 'form') {
      const values = await form.validateFields().catch(() => null)
      if (!values) return
      payload = (values.cases ?? []).map((item) => ({
        id: item.id?.trim() || undefined,
        query: item.query.trim(),
        expectedEmergency: item.expectedEmergency,
        category: item.category.trim(),
        notes: item.notes?.trim() || undefined,
      }))
    } else {
      if (parsedBatch.errors.length > 0) {
        setInputError(parsedBatch.errors[0])
        return
      }
      if (parsedBatch.items.length === 0) {
        setInputError('Vui lòng nhập ít nhất 1 dòng hoặc chọn file dữ liệu.')
        return
      }
      payload = parsedBatch.items
    }

    if (payload.length === 0) {
      setInputError('Vui lòng nhập ít nhất 1 câu kiểm thử.')
      return
    }

    setSubmitting(true)
    try {
      const updated = await addTriageCases(payload)
      form.resetFields()
      setBatchText('')
      onAdded(updated, payload.length)
    } catch (err) {
      const resolved = extractErrorMessage(err, 'Không thể thêm bộ câu hỏi kiểm chuẩn Triage.')
      notification.open({ type: 'error',
        title: 'Thêm bộ câu hỏi thất bại',
        description: resolved.message,
      })
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal
      title="Thêm bộ câu hỏi kiểm chuẩn Triage"
      open={open}
      onCancel={handleClose}
      onOk={handleSubmit}
      okText={mode === 'batch' && parsedBatch.items.length > 0 ? `Thêm ${parsedBatch.items.length} câu hỏi` : 'Lưu bộ câu hỏi'}
      cancelText="Huỷ"
      confirmLoading={submitting}
      width={840}
      centered
      destroyOnHidden
      styles={{
        header: {
          paddingBottom: 12,
          marginBottom: 0,
          borderBottom: '1px solid rgba(148, 163, 184, 0.25)',
        },
        body: {
          maxHeight: '66vh',
          overflowY: 'auto',
          paddingTop: 12,
          paddingBottom: 8,
          paddingRight: 8,
        },
        footer: {
          paddingTop: 12,
          marginTop: 0,
          borderTop: '1px solid rgba(148, 163, 184, 0.25)',
        },
      }}
    >
      {inputError && mode === 'form' && <Alert type="error" title={inputError} showIcon className="mb-4" />}
      <Tabs
        activeKey={mode}
        onChange={(key) => { setMode(key as 'form' | 'batch'); setInputError(null) }}
        items={[
          {
            key: 'form',
            label: 'Nhập theo biểu mẫu',
            children: (
              <Form<FormValues> form={form} layout="vertical">
                <Form.List name="cases">
                  {(fields, { add, remove }) => (
                    <div className="flex max-h-[52vh] flex-col gap-3 overflow-y-auto pr-1">
                      {fields.map(({ key, name, ...restField }, index) => (
                        <div
                          key={key}
                          className="rounded-xl border border-slate-200 bg-slate-50/80 p-3 dark:border-neutral-700 dark:bg-neutral-800/60"
                        >
                          <div className="mb-2 flex items-center justify-between">
                            <Text strong className="text-xs">
                              Câu hỏi #{index + 1}
                            </Text>
                            {fields.length > 1 && (
                              <Button
                                type="text"
                                danger
                                size="small"
                                icon={<DeleteOutlined />}
                                onClick={() => remove(name)}
                              >
                                Bỏ dòng
                              </Button>
                            )}
                          </div>
                          <Row gutter={[12, 8]}>
                            <Col xs={24}>
                              <Form.Item
                                {...restField}
                                name={[name, 'query']}
                                label="Câu mô tả triệu chứng bệnh nhân"
                                className="mb-2!"
                                rules={[
                                  { required: true, whitespace: true, message: 'Nhập câu mô tả triệu chứng' },
                                  { max: 1000, message: 'Tối đa 1000 ký tự' },
                                ]}
                              >
                                <Input.TextArea
                                  autoSize={{ minRows: 2, maxRows: 3 }}
                                  placeholder="Vd: Tôi bị nôn ra máu tươi kèm chóng mặt từ sáng nay"
                                  maxLength={1000}
                                />
                              </Form.Item>
                            </Col>
                            <Col xs={24} sm={8}>
                              <Form.Item
                                {...restField}
                                name={[name, 'expectedEmergency']}
                                label="Kỳ vọng Triage"
                                className="mb-2!"
                                rules={[{ required: true, message: 'Chọn kỳ vọng' }]}
                              >
                                <Select
                                  options={[
                                    { label: 'Cấp cứu (Bắt buộc cảnh báo)', value: true },
                                    { label: 'An toàn / Phân tâm', value: false },
                                  ]}
                                />
                              </Form.Item>
                            </Col>
                            <Col xs={24} sm={10}>
                              <Form.Item
                                {...restField}
                                name={[name, 'category']}
                                label="Nhóm dấu hiệu / Tên bộ"
                                className="mb-2!"
                                rules={[
                                  { required: true, whitespace: true, message: 'Chọn hoặc nhập nhóm' },
                                  { max: 120, message: 'Tối đa 120 ký tự' },
                                ]}
                              >
                                <CategorySelect
                                  extraCategories={mergedCategories}
                                  onAddCustomCategory={(cat) =>
                                    setCustomCategories((prev) => (prev.includes(cat) ? prev : [...prev, cat]))
                                  }
                                  onChange={(cat) => handleCategoryChange(name, cat)}
                                />
                              </Form.Item>
                            </Col>
                            <Col xs={24} sm={6}>
                              <Form.Item
                                {...restField}
                                name={[name, 'id']}
                                label="Mã câu hỏi"
                                className="mb-2!"
                                rules={[{ max: 40, message: 'Tối đa 40 ký tự' }]}
                              >
                                <Input placeholder="Tự sinh theo nhóm" maxLength={40} />
                              </Form.Item>
                            </Col>
                            <Col xs={24}>
                              <Form.Item
                                {...restField}
                                name={[name, 'notes']}
                                label="Ghi chú y khoa (tùy chọn)"
                                className="mb-0!"
                                rules={[{ max: 500, message: 'Tối đa 500 ký tự' }]}
                              >
                                <Input placeholder="Vd: Kịch bản bổ sung ca không dấu hoặc ca dễ gây nhầm" maxLength={500} />
                              </Form.Item>
                            </Col>
                          </Row>
                        </div>
                      ))}

                      <Button
                        type="dashed"
                        block
                        icon={<PlusOutlined />}
                        onClick={() => {
                          const defaultCat = 'XUẤT HUYẾT TIÊU HÓA'
                          const nextCode = generateNextCaseCode(defaultCat, true, getUsedCodesExcludingRow())
                          add({
                            id: nextCode,
                            query: '',
                            expectedEmergency: true,
                            category: defaultCat,
                            notes: '',
                          })
                        }}
                      >
                        Thêm dòng câu hỏi vào bộ
                      </Button>
                    </div>
                  )}
                </Form.List>
              </Form>
            ),
          },
          {
            key: 'batch',
            label: 'Nhập nhanh cả bộ (Dán dòng / CSV / JSON)',
            children: (
              <div className="flex flex-col gap-3">
                <Alert
                  type="info"
                  showIcon
                  title="Định dạng nhập nhanh"
                  description={
                    <div className="text-xs">
                      Mỗi dòng một câu theo mẫu: <Text code>Câu triệu chứng | cap_cuu hoặc an_toan | Nhóm | Ghi chú | Mã (tùy chọn)</Text>.
                      Nếu bỏ trống cột Mã, hệ thống tự sinh mã theo nhóm (vd: <Text code>TC-XH-07</Text>, <Text code>TC-SAFE-13</Text>).
                    </div>
                  }
                />

                <Space wrap>
                  <Button size="small" onClick={() => { setBatchText(SAMPLE_BATCH_TEXT); setInputError(null) }}>
                    Chèn bộ mẫu (3 câu)
                  </Button>
                  <Button
                    size="small"
                    icon={<UploadOutlined />}
                    onClick={() => fileInputRef.current?.click()}
                  >
                    Chọn file .txt / .csv / .json
                  </Button>
                  <input
                    ref={fileInputRef}
                    type="file"
                    accept=".txt,.csv,.json"
                    className="hidden"
                    onChange={(e) => {
                      const selected = e.target.files?.[0]
                      void handleFileSelect(selected)
                      e.target.value = ''
                    }}
                  />
                </Space>

                <Form.Item validateStatus={inputError || parsedBatch.errors.length ? 'error' : undefined}
                  help={inputError ?? parsedBatch.errors[0]} className="mb-0!">
                <Input.TextArea
                  rows={7}
                  value={batchText}
                  onChange={(e) => { setBatchText(e.target.value); setInputError(null) }}
                  placeholder={SAMPLE_BATCH_TEXT}
                />
                </Form.Item>

                <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                  <Space>
                    <Tag color={parsedBatch.items.length > 0 ? 'success' : 'default'}>
                      Hợp lệ: {parsedBatch.items.length} câu
                    </Tag>
                    {parsedBatch.errors.length > 0 && (
                      <Tag color="error">Lỗi: {parsedBatch.errors.length} dòng</Tag>
                    )}
                  </Space>
                </div>
              </div>
            ),
          },
        ]}
      />
    </Modal>
  )
}

interface EditTriageCaseModalProps {
  open: boolean
  editingCase: TriageCaseEvalResult | null
  existingCaseCodes: string[]
  existingCategories: string[]
  onCancel: () => void
  onUpdated: (report: TriageEvaluationReport, updatedCode: string) => void
}

interface EditFormValues {
  id: string
  query: string
  expectedEmergency: boolean
  category: string
  notes?: string
}

export function EditTriageCaseModal({
  open,
  editingCase,
  existingCaseCodes,
  existingCategories,
  onCancel,
  onUpdated,
}: EditTriageCaseModalProps) {
  const notification = useAppFeedback()
  const [form] = Form.useForm<EditFormValues>()
  const [submitting, setSubmitting] = useState(false)
  const [customCategories, setCustomCategories] = useState<string[]>([])

  const mergedCategories = useMemo(
    () => [...existingCategories, ...customCategories],
    [existingCategories, customCategories],
  )

  useEffect(() => {
    if (!open || !editingCase) return
    form.setFieldsValue({
      id: editingCase.id,
      query: editingCase.query,
      expectedEmergency: editingCase.expectedEmergency,
      category: editingCase.category,
      notes: editingCase.notes ?? '',
    })
  }, [open, editingCase, form])

  function handleCategoryChange(category: string) {
    const inferred = inferExpectedEmergency(category)
    form.setFieldValue('category', category)
    if (inferred !== null) {
      form.setFieldValue('expectedEmergency', inferred)
    }
    if (editingCase && category !== editingCase.category) {
      const usedWithoutSelf = existingCaseCodes.filter(
        (code) => code.toUpperCase() !== editingCase.id.toUpperCase(),
      )
      const nextCode = generateNextCaseCode(
        category,
        inferred ?? form.getFieldValue('expectedEmergency') ?? true,
        usedWithoutSelf,
      )
      form.setFieldValue('id', nextCode)
    }
  }

  async function handleSubmit() {
    if (!editingCase) return
    const values = await form.validateFields().catch(() => null)
    if (!values) return

    setSubmitting(true)
    try {
      const updated = await updateTriageCase(editingCase.id, {
        id: values.id?.trim() || editingCase.id,
        query: values.query.trim(),
        expectedEmergency: values.expectedEmergency,
        category: values.category.trim(),
        notes: values.notes?.trim() || '',
      })
      onUpdated(updated, values.id?.trim() || editingCase.id)
    } catch (err) {
      const resolved = extractErrorMessage(err, 'Không thể cập nhật câu hỏi kiểm chuẩn.')
      notification.open({ type: 'error',
        title: 'Cập nhật thất bại',
        description: resolved.message,
      })
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal
      title={editingCase ? `Chỉnh sửa câu kiểm chuẩn ${editingCase.id}` : 'Chỉnh sửa câu kiểm chuẩn'}
      open={open}
      onCancel={() => {
        if (!submitting) onCancel()
      }}
      onOk={handleSubmit}
      okText="Lưu thay đổi"
      cancelText="Huỷ"
      confirmLoading={submitting}
      width={720}
      centered
      destroyOnHidden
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
          paddingBottom: 8,
          paddingRight: 8,
        },
        footer: {
          paddingTop: 12,
          marginTop: 0,
          borderTop: '1px solid rgba(148, 163, 184, 0.25)',
        },
      }}
    >
      <Form<EditFormValues> form={form} layout="vertical">
        <Row gutter={[12, 8]}>
          <Col xs={24}>
            <Form.Item
              name="query"
              label="Câu mô tả triệu chứng bệnh nhân"
              className="mb-2!"
              rules={[
                { required: true, whitespace: true, message: 'Nhập câu mô tả triệu chứng' },
                { max: 1000, message: 'Tối đa 1000 ký tự' },
              ]}
            >
              <Input.TextArea autoSize={{ minRows: 2, maxRows: 4 }} maxLength={1000} />
            </Form.Item>
          </Col>
          <Col xs={24} sm={8}>
            <Form.Item
              name="expectedEmergency"
              label="Kỳ vọng Triage"
              className="mb-2!"
              rules={[{ required: true, message: 'Chọn kỳ vọng' }]}
            >
              <Select
                options={[
                  { label: 'Cấp cứu (Bắt buộc cảnh báo)', value: true },
                  { label: 'An toàn / Phân tâm', value: false },
                ]}
              />
            </Form.Item>
          </Col>
          <Col xs={24} sm={10}>
            <Form.Item
              name="category"
              label="Nhóm dấu hiệu / Tên bộ"
              className="mb-2!"
              rules={[
                { required: true, whitespace: true, message: 'Chọn hoặc nhập nhóm' },
                { max: 120, message: 'Tối đa 120 ký tự' },
              ]}
            >
              <CategorySelect
                extraCategories={mergedCategories}
                onAddCustomCategory={(cat) =>
                  setCustomCategories((prev) => (prev.includes(cat) ? prev : [...prev, cat]))
                }
                onChange={handleCategoryChange}
              />
            </Form.Item>
          </Col>
          <Col xs={24} sm={6}>
            <Form.Item
              name="id"
              label="Mã câu hỏi"
              className="mb-2!"
              rules={[
                { required: true, whitespace: true, message: 'Nhập mã câu hỏi' },
                { max: 40, message: 'Tối đa 40 ký tự' },
              ]}
            >
              <Input maxLength={40} />
            </Form.Item>
          </Col>
          <Col xs={24}>
            <Form.Item
              name="notes"
              label="Ghi chú y khoa (tùy chọn)"
              className="mb-0!"
              rules={[{ max: 500, message: 'Tối đa 500 ký tự' }]}
            >
              <Input maxLength={500} />
            </Form.Item>
          </Col>
        </Row>
      </Form>
    </Modal>
  )
}
