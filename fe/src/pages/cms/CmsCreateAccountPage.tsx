import { useAppFeedback } from '../../hooks/useAppFeedback'
import { CopyOutlined, ReloadOutlined, UserAddOutlined } from '@ant-design/icons'
import { Alert, Button, Card, Form, Input, Select, Typography } from 'antd'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { createCmsAccount, type CmsPermissionRole } from '../../api/cmsRbac'
import { CmsAppShell } from '../../components/cms/CmsAppShell'
import {
  isAtMostUtf8Bytes,
  meetsPasswordRequirements,
  PASSWORD_REQUIREMENTS_MESSAGE,
} from '../../lib/validation'

const { Title, Text, Paragraph } = Typography

const ROLE_OPTIONS: { value: CmsPermissionRole; label: string }[] = [
  { value: 'ADMIN', label: 'Admin' },
  { value: 'CONTENT_EDITOR', label: 'Biên tập chuyên môn y khoa' },
  { value: 'CONTENT_AUTHOR', label: 'Cộng tác viên nội dung' },
  { value: 'OPERATIONS', label: 'Giám sát vận hành' },
]

const UPPER = 'ABCDEFGHJKLMNPQRSTUVWXYZ'
const LOWER = 'abcdefghjkmnpqrstuvwxyz'
const DIGIT = '23456789'
const SPECIAL = '!@#$%*?'

// Dam bao luon dat PasswordPolicy (>=8 ky tu, co hoa/so/ky tu dac biet) du random the nao.
function generatePassword(): string {
  const pick = (chars: string) => chars[Math.floor(Math.random() * chars.length)]
  const all = UPPER + LOWER + DIGIT + SPECIAL
  const required = [pick(UPPER), pick(LOWER), pick(DIGIT), pick(SPECIAL)]
  const rest = Array.from({ length: 6 }, () => pick(all))
  return [...required, ...rest].sort(() => Math.random() - 0.5).join('')
}

interface FormValues {
  fullName: string
  email: string
  role: CmsPermissionRole
  password: string
}

export default function CmsCreateAccountPage() {
  const message = useAppFeedback()
  const navigate = useNavigate()
  const [form] = Form.useForm<FormValues>()
  const passwordValue = Form.useWatch('password', form) ?? ''
  const [passwordHasErrors, setPasswordHasErrors] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [created, setCreated] = useState<{ fullName: string; password: string } | null>(null)

  async function onFinish(values: FormValues) {
    setSubmitting(true)
    try {
      await createCmsAccount(values)
      setCreated({ fullName: values.fullName, password: values.password })
    } catch (err) {
      message.error(err instanceof Error ? err.message : 'Không thể tạo tài khoản.')
    } finally {
      setSubmitting(false)
    }
  }

  async function copyPassword() {
    if (!created) return
    try {
      await navigator.clipboard.writeText(created.password)
      message.success('Đã sao chép mật khẩu.')
    } catch {
      message.error('Không thể sao chép mật khẩu. Vui lòng chọn và sao chép thủ công.')
    }
  }

  if (created) {
    return (
      <CmsAppShell>
        <div className="mx-auto w-full max-w-xl">
          <Card className="rounded-2xl border-black/5 shadow-sm dark:border-neutral-700! dark:bg-neutral-800!">
            <Title level={4} className="mb-1!">✓ Đã tạo tài khoản cho "{created.fullName}"</Title>
            <Paragraph type="secondary" className="mb-4!">
              Mật khẩu ban đầu chỉ hiện <strong>duy nhất 1 lần</strong> ngay tại đây — hãy gửi cho nhân sự này ngay,
              không thể xem lại sau khi rời khỏi màn hình này.
            </Paragraph>
            <div className="mb-4 flex items-center gap-2 rounded-xl bg-gray-50 p-3 font-mono text-base dark:bg-white/5">
              <span className="grow">{created.password}</span>
              <Button icon={<CopyOutlined />} onClick={copyPassword}>Sao chép</Button>
            </div>
            <Alert
              type="info"
              showIcon
              className="mb-4"
              title="Khuyến nghị nhắc nhân sự đổi mật khẩu ngay sau lần đăng nhập đầu tiên."
            />
            <Button type="primary" onClick={() => navigate('/cms/rbac')}>Về danh sách Phân quyền</Button>
          </Card>
        </div>
      </CmsAppShell>
    )
  }

  return (
    <CmsAppShell>
      <div className="mx-auto w-full max-w-xl">
        <Link to="/cms/rbac" className="mb-3 inline-block text-sm">‹ Quay lại Phân quyền nhân sự</Link>
        <Title level={3} className="mb-1! mt-1!"><UserAddOutlined className="mr-2" />Tạo tài khoản nhân sự CMS</Title>
        <Text type="secondary">Chỉ Admin mới có quyền tạo tài khoản nhân sự nội bộ.</Text>
        <Card className="mt-4 rounded-2xl border-black/5 shadow-sm dark:border-neutral-700! dark:bg-neutral-800!">
          <Form<FormValues>
            form={form}
            layout="vertical"
            onFinish={onFinish}
            onFieldsChange={() => setPasswordHasErrors(form.getFieldError('password').length > 0)}
            disabled={submitting}
          >
            <Form.Item
              label="Họ và tên"
              name="fullName"
              rules={[
                { required: true, whitespace: true, message: 'Nhập họ và tên' },
                { max: 255, message: 'Họ và tên tối đa 255 ký tự' },
              ]}
            >
              <Input placeholder="Vd: Lê Văn E" maxLength={255} />
            </Form.Item>
            <Form.Item
              label="Email"
              name="email"
              rules={[{ required: true, type: 'email', message: 'Nhập đúng định dạng email' }]}
            >
              <Input placeholder="ten@gastroai.vn" autoComplete="off" />
            </Form.Item>
            <Form.Item label="Vai trò" name="role" rules={[{ required: true, message: 'Chọn 1 vai trò' }]}>
              <Select placeholder="Chọn vai trò..." options={ROLE_OPTIONS} />
            </Form.Item>
            <Form.Item
              label="Mật khẩu ban đầu"
              name="password"
              extra={!passwordValue && !passwordHasErrors ? PASSWORD_REQUIREMENTS_MESSAGE : undefined}
              validateFirst
              rules={[
                { required: true, message: 'Nhập mật khẩu ban đầu' },
                { max: 72, message: 'Mật khẩu tối đa 72 ký tự' },
                {
                  validator: (_, value: string) =>
                    !value || isAtMostUtf8Bytes(value, 72)
                      ? Promise.resolve()
                      : Promise.reject(new Error('Mật khẩu tối đa 72 byte UTF-8')),
                },
                {
                  validator: (_, value: string) =>
                    !value || meetsPasswordRequirements(value)
                      ? Promise.resolve()
                      : Promise.reject(new Error(PASSWORD_REQUIREMENTS_MESSAGE)),
                },
              ]}
            >
              <Input.Password
                placeholder="Nhập hoặc bấm Tạo ngẫu nhiên"
                addonAfter={
                  <ReloadOutlined onClick={() => form.setFieldValue('password', generatePassword())} />
                }
              />
            </Form.Item>
            <Button type="primary" htmlType="submit" loading={submitting}>Tạo tài khoản</Button>
          </Form>
        </Card>
      </div>
    </CmsAppShell>
  )
}
