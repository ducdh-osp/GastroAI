import { EyeOutlined, MailOutlined, SaveOutlined } from '@ant-design/icons'
import { Alert, Button, Card, Form, Input, Modal, Select, Space, Spin, Tag, Typography } from 'antd'
import { useEffect, useMemo, useState } from 'react'
import {
  listEmailTemplates,
  previewEmailTemplate,
  updateEmailTemplate,
  type EmailTemplate,
  type EmailTemplateCode,
  type EmailTemplateContent,
  type RenderedEmail,
} from '../../api/cmsEmailTemplates'
import { CmsAppShell } from '../../components/cms/CmsAppShell'
import { RichTextEditor } from '../../components/editor/RichTextEditor'
import { useAppFeedback } from '../../hooks/useAppFeedback'

const { Title, Text, Paragraph } = Typography

export default function CmsEmailTemplatesPage() {
  const feedback = useAppFeedback()
  const [templates, setTemplates] = useState<EmailTemplate[]>([])
  const [selectedCode, setSelectedCode] = useState<EmailTemplateCode | null>(null)
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [previewing, setPreviewing] = useState(false)
  const [preview, setPreview] = useState<RenderedEmail | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [retryCount, setRetryCount] = useState(0)
  const [form] = Form.useForm<EmailTemplateContent>()

  const selected = useMemo(
    () => templates.find((template) => template.code === selectedCode) ?? null,
    [templates, selectedCode],
  )

  useEffect(() => {
    let cancelled = false
    setLoading(true)
    setError(null)
    listEmailTemplates()
      .then((items) => {
        if (cancelled) return
        setTemplates(items)
        const firstTemplate = items[0] ?? null
        setSelectedCode(firstTemplate?.code ?? null)
        if (firstTemplate) {
          form.setFieldsValue({
            subjectTemplate: firstTemplate.subjectTemplate,
            htmlBodyTemplate: firstTemplate.htmlBodyTemplate,
            textBodyTemplate: firstTemplate.textBodyTemplate,
          })
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) setError(reason instanceof Error ? reason.message : 'Không thể tải mẫu email.')
      })
      .finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [form, retryCount])

  function handleTemplateChange(code: EmailTemplateCode) {
    const template = templates.find((item) => item.code === code)
    setSelectedCode(code)
    if (template) {
      form.setFieldsValue({
        subjectTemplate: template.subjectTemplate,
        htmlBodyTemplate: template.htmlBodyTemplate,
        textBodyTemplate: template.textBodyTemplate,
      })
    }
    setPreview(null)
    setError(null)
  }

  async function handleSave(values: EmailTemplateContent) {
    if (!selected) return
    setSaving(true)
    setError(null)
    try {
      const updated = await updateEmailTemplate(selected.code, values, selected.version)
      setTemplates((current) => current.map((item) => item.code === updated.code ? updated : item))
      feedback.success('Đã lưu mẫu email. Nội dung mới sẽ áp dụng cho các email được gửi tiếp theo.')
    } catch (reason) {
      feedback.error(reason instanceof Error ? reason.message : 'Không thể lưu mẫu email.')
    } finally {
      setSaving(false)
    }
  }

  async function handlePreview() {
    if (!selected) return
    setPreviewing(true)
    setError(null)
    try {
      const values = await form.validateFields()
      setPreview(await previewEmailTemplate(selected.code, values))
    } catch (reason) {
      if (reason && typeof reason === 'object' && 'errorFields' in reason) return
      feedback.error(reason instanceof Error ? reason.message : 'Không thể xem trước mẫu email.')
    } finally {
      setPreviewing(false)
    }
  }

  return (
    <CmsAppShell>
      <div className="w-full">
        <div className="mb-6">
          <Text type="secondary">Cấu hình</Text>
          <Title level={2} className="mb-1! mt-1!">
            <MailOutlined className="mr-2" />
            Mẫu email hệ thống
          </Title>
          <Paragraph type="secondary">
            Chỉnh nội dung email xác thực, đặt lại mật khẩu và nhắc uống thuốc offline mà không cần sửa code.
            Chỉ Admin có quyền truy cập.
          </Paragraph>
        </div>

        {error && <Alert type="error" title={error} showIcon className="mb-4"
          action={<Button loading={loading} onClick={() => setRetryCount((count) => count + 1)}>Thử lại</Button>} />}

        {loading ? <div className="py-16 text-center"><Spin size="large" /></div> : (
          <div className="grid gap-5 lg:grid-cols-[280px_minmax(0,1fr)]">
            <Card className="h-fit rounded-2xl border-black/5 shadow-sm dark:border-neutral-700! dark:bg-neutral-800!">
              <Text strong>Loại email</Text>
              <Select<EmailTemplateCode>
                className="mt-3 w-full"
                value={selectedCode ?? undefined}
                onChange={handleTemplateChange}
                options={templates.map((template) => ({ value: template.code, label: template.displayName }))}
              />
              {selected && (
                <div className="mt-5 space-y-3">
                  <div>
                    <Text type="secondary" className="text-xs">Placeholder được phép</Text>
                    <div className="mt-2 flex flex-wrap gap-1.5">
                      {selected.allowedVariables.map((variable) => (
                        <Tag key={variable} color="cyan">{`{{${variable}}}`}</Tag>
                      ))}
                    </div>
                  </div>
                  <Text type="secondary" className="block text-xs">
                    Phiên bản {selected.version}
                    {selected.updatedById ? ` · Admin #${selected.updatedById}` : ''}
                  </Text>
                  <Text type="secondary" className="block text-xs">
                    Cập nhật: {new Date(selected.updatedAt).toLocaleString('vi-VN')}
                  </Text>
                </div>
              )}
            </Card>

            <div className="space-y-5">
              <Card className="rounded-2xl border-black/5 shadow-sm dark:border-neutral-700! dark:bg-neutral-800!">
                <Form<EmailTemplateContent> form={form} layout="vertical" onFinish={handleSave} disabled={!selected || saving}>
                  <Form.Item
                    label="Tiêu đề email"
                    name="subjectTemplate"
                    rules={[{ required: true, message: 'Nhập tiêu đề email' }, { max: 255, message: 'Tối đa 255 ký tự' }]}
                  >
                    <Input maxLength={255} showCount />
                  </Form.Item>
                  <Form.Item
                    label="Nội dung email"
                    name="htmlBodyTemplate"
                    extra="Soạn nội dung như văn bản thông thường. Có thể in đậm, in nghiêng, tạo danh sách và chèn liên kết; các placeholder bên trái vẫn dùng được trong nội dung."
                    rules={[{ required: true, message: 'Nhập nội dung email' }, { max: 100000, message: 'Tối đa 100.000 ký tự' }]}
                  >
                    <RichTextEditor
                      disabled={!selected || saving}
                      format="html"
                      minHeight={280}
                      placeholder="Nhập nội dung email..."
                    />
                  </Form.Item>
                  <Form.Item
                    label="Nội dung text dự phòng"
                    name="textBodyTemplate"
                    extra="Dùng khi ứng dụng email của người nhận không hiển thị HTML."
                    rules={[{ required: true, message: 'Nhập nội dung text' }, { max: 100000, message: 'Tối đa 100.000 ký tự' }]}
                  >
                    <Input.TextArea rows={6} maxLength={100000} />
                  </Form.Item>
                  <Space wrap>
                    <Button type="primary" htmlType="submit" icon={<SaveOutlined />} loading={saving}>Lưu mẫu</Button>
                    <Button icon={<EyeOutlined />} onClick={() => void handlePreview()} loading={previewing}>Xem trước</Button>
                  </Space>
                </Form>
              </Card>
            </div>
          </div>
        )}
      </div>

      <Modal
        title={preview ? `Xem trước: ${preview.subject}` : 'Xem trước email'}
        open={Boolean(preview)}
        onCancel={() => setPreview(null)}
        footer={<Button onClick={() => setPreview(null)}>Đóng</Button>}
        width={760}
      >
        {preview && (
          <div className="space-y-4">
            <div>
              <Text strong>HTML</Text>
              <iframe
                title="Xem trước nội dung email"
                sandbox=""
                srcDoc={preview.htmlBody}
                className="mt-2 h-80 w-full rounded-lg border border-slate-200 bg-white"
              />
            </div>
            <div>
              <Text strong>Text dự phòng</Text>
              <pre className="mt-2 whitespace-pre-wrap rounded-lg bg-slate-50 p-4 text-sm dark:bg-slate-900">{preview.textBody}</pre>
            </div>
          </div>
        )}
      </Modal>
    </CmsAppShell>
  )
}
