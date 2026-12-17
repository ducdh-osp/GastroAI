import { Form, Input, Modal, DatePicker, InputNumber, Select } from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import { useEffect, useState } from 'react'
import type { FoodDiaryEntry, FoodDiaryEntryRequest } from '../../api/foodDiary'
import { disableFutureTime, isFutureDateTime } from '../../lib/dateTime'
import { parseFoodNames, splitFoodNames } from '../../lib/foodNames'

interface FoodDiaryEntryModalProps {
  open: boolean
  entry: FoodDiaryEntry | null
  saving: boolean
  onCancel: () => void
  onSubmit: (payload: FoodDiaryEntryRequest) => void
}

interface FoodDiaryEntryFormValues {
  eatenAt: Dayjs
  foods: string[]
  mealType: 'BREAKFAST' | 'LUNCH' | 'DINNER' | 'SNACK' | 'OTHER'
  symptomsAfterMeal: string
  symptomOnsetMinutes: number | null
  notes: string
}

export function FoodDiaryEntryModal({ open, entry, saving, onCancel, onSubmit }: FoodDiaryEntryModalProps) {
  const [form] = Form.useForm<FoodDiaryEntryFormValues>()
  const [foodSearch, setFoodSearch] = useState('')

  useEffect(() => {
    if (!open) return
    setFoodSearch('')
    form.setFieldsValue({
      eatenAt: entry ? dayjs(entry.eatenAt) : dayjs(),
      foods: parseFoodNames(entry?.description ?? ''),
      mealType: entry?.mealType ?? 'OTHER',
      symptomsAfterMeal: entry?.symptomsAfterMeal ?? '',
      symptomOnsetMinutes: entry?.symptomOnsetMinutes ?? null,
      notes: entry?.notes ?? '',
    })
  }, [open, entry, form])

  function handleOk() {
    // Include the last typed dish even when the user clicks Save without pressing Enter.
    const foods = parseFoodNames([...(form.getFieldValue('foods') ?? []), foodSearch].join(', '))
    form.setFieldValue('foods', foods)
    setFoodSearch('')
    form.validateFields().then((values) => {
      if (isFutureDateTime(values.eatenAt)) {
        form.setFields([{ name: 'eatenAt', errors: ['Thời điểm không được ở tương lai'] }])
        return
      }
      onSubmit({
        eatenAt: values.eatenAt.toISOString(),
        description: values.foods.join(', '),
        mealType: values.mealType,
        symptomsAfterMeal: values.symptomsAfterMeal?.trim() || null,
        symptomOnsetMinutes: values.symptomOnsetMinutes ?? null,
        notes: values.notes?.trim() || null,
      })
    }).catch(() => { /* Form displays validation errors next to the relevant fields. */ })
  }

  return (
    <Modal
      title={entry ? 'Sửa nhật ký ăn uống' : 'Thêm nhật ký ăn uống'}
      open={open}
      onCancel={onCancel}
      onOk={handleOk}
      confirmLoading={saving}
      okText={entry ? 'Lưu thay đổi' : 'Thêm'}
      cancelText="Huỷ"
    >
      <Form<FoodDiaryEntryFormValues> form={form} layout="vertical" className="mt-4">
        <Form.Item label="Thời điểm ăn" name="eatenAt" rules={[{ required: true, message: 'Chọn thời điểm ăn' }]}>
          <DatePicker
            showTime
            className="w-full"
            format="DD/MM/YYYY HH:mm"
            disabledDate={(d) => d.isAfter(dayjs(), 'day')}
            disabledTime={disableFutureTime}
          />
        </Form.Item>
        <Form.Item
          label="Món ăn"
          name="foods"
          normalize={(values: string[]) => parseFoodNames(values.join(', '))}
          rules={[
            { type: 'array', required: true, min: 1, message: 'Nhập ít nhất một món ăn' },
            { validator: (_, values: string[] = []) => values.join(', ').length <= 500
              ? Promise.resolve()
              : Promise.reject(new Error('Các món ăn tối đa 500 ký tự')) },
          ]}
          extra={<div className="pt-2">Nhấn Enter hoặc dùng dấu phân cách để tách món.</div>}
        >
          <Select
            mode="tags"
            tokenSeparators={(input) => splitFoodNames(input, true)}
            searchValue={foodSearch}
            onSearch={setFoodSearch}
            onChange={() => setFoodSearch('')}
            placeholder="Nhập món ăn rồi nhấn Enter"
            className="w-full"
          />
        </Form.Item>
        <Form.Item label="Phân loại bữa" name="mealType" rules={[{ required: true, message: 'Chọn loại bữa' }]}>
          <Select options={[{ value: 'BREAKFAST', label: 'Bữa sáng' }, { value: 'LUNCH', label: 'Bữa trưa' }, { value: 'DINNER', label: 'Bữa tối' }, { value: 'SNACK', label: 'Bữa phụ' }, { value: 'OTHER', label: 'Khác' }]} />
        </Form.Item>
        <Form.Item label="Triệu chứng sau ăn" name="symptomsAfterMeal" rules={[{ max: 1000, message: 'Triệu chứng tối đa 1000 ký tự' }]}>
          <Input.TextArea rows={2} maxLength={1000} showCount placeholder="Vd: đầy bụng, đau bụng, tiêu chảy..." />
        </Form.Item>
        <Form.Item label="Thời gian khởi phát (phút)" name="symptomOnsetMinutes">
          <InputNumber min={0} max={10080} className="w-full" placeholder="Để trống nếu không ghi nhận" />
        </Form.Item>
        <Form.Item label="Ghi chú" name="notes" rules={[{ max: 5000, message: 'Ghi chú tối đa 5000 ký tự' }]}>
          <Input.TextArea rows={3} maxLength={5000} showCount placeholder="Vd: cảm giác sau khi ăn, khẩu phần..." />
        </Form.Item>
      </Form>
    </Modal>
  )
}
