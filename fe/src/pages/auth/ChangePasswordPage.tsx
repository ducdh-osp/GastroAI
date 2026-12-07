import { Alert, Button, Card, Form, Input, Typography } from 'antd'
import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { changePassword } from '../../api/auth'
import { AppShell } from '../../components/layout/AppShell'
import { useAuth } from '../../stores/authStore'
import {
  isAtMostUtf8Bytes,
  meetsPasswordRequirements,
  PASSWORD_REQUIREMENTS_MESSAGE,
} from '../../lib/validation'

const { Title, Text } = Typography

interface ChangePasswordFormValues {
  currentPassword: string
  newPassword: string
  confirmPassword: string
}

function mapChangePasswordError(err: unknown): string {
  const resp = (err as { response?: { status?: number; data?: { message?: string; lockedUntil?: string } } })?.response
  if (resp?.status === 423) {
    const until = resp.data?.lockedUntil
      ? new Date(resp.data.lockedUntil).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })
      : null
    return until
      ? `Tài khoản tạm bị khóa do nhập sai mật khẩu nhiều lần. Vui lòng thử lại sau ${until}.`
      : 'Tài khoản tạm bị khóa do nhập sai mật khẩu nhiều lần. Vui lòng thử lại sau.'
  }
  const raw = resp?.data?.message
  if (raw === 'Mat khau hien tai khong dung') return 'Mật khẩu hiện tại không đúng.'
  if (raw === 'Mat khau khong duoc vuot qua 72 byte UTF-8') return 'Mật khẩu tối đa 72 byte UTF-8.'
  return raw ?? (err instanceof Error ? err.message : 'Không thể đổi mật khẩu.')
}

export default function ChangePasswordPage() {
  const { logout } = useAuth()
  const navigate = useNavigate()
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)
  const redirectTimerRef = useRef<number | null>(null)

  useEffect(() => () => {
    if (redirectTimerRef.current !== null) {
      window.clearTimeout(redirectTimerRef.current)
    }
  }, [])

  async function onFinish(values: ChangePasswordFormValues) {
    setError(null)
    setSuccess(null)
    if (values.newPassword !== values.confirmPassword) {
      setError('Mật khẩu xác nhận không khớp.')
      return
    }

    setLoading(true)
    try {
      await changePassword({ currentPassword: values.currentPassword, newPassword: values.newPassword })
      // BE tăng tokenVersion khi đổi mật khẩu nên JWT hiện tại hết hiệu lực ngay — đăng xuất
      // luôn thay vì để lại trạng thái "tưởng còn đăng nhập" nhưng gọi API nào cũng lỗi.
      setSuccess('Đổi mật khẩu thành công. Vui lòng đăng nhập lại...')
      redirectTimerRef.current = window.setTimeout(() => {
        void (async () => {
          await logout()
          navigate('/login', { replace: true })
        })()
      }, 1500)
    } catch (err: unknown) {
      setError(mapChangePasswordError(err))
    } finally {
      setLoading(false)
    }
  }

  return (
    <AppShell>
      <div className="mx-auto flex min-h-full w-full max-w-md flex-col justify-center py-4">
        <Card className="rounded-2xl border-black/5 shadow-sm dark:border-neutral-700! dark:bg-neutral-800!">
          <Title level={3} className="mb-1!">Đổi mật khẩu</Title>
          <Text type="secondary">Nhập mật khẩu hiện tại và mật khẩu mới để bảo vệ tài khoản.</Text>
          {error && <Alert type="error" title={error} showIcon className="my-4!" />}
          {success && <Alert type="success" title={success} showIcon className="my-4!" />}
          <Form<ChangePasswordFormValues> layout="vertical" onFinish={onFinish} disabled={loading} className="mt-4!">
            <Form.Item label="Mật khẩu hiện tại" name="currentPassword" rules={[{ required: true, message: 'Nhập mật khẩu hiện tại' }, { max: 72, message: 'Mật khẩu tối đa 72 ký tự' }, { validator: (_, value: string) => !value || isAtMostUtf8Bytes(value, 72) ? Promise.resolve() : Promise.reject(new Error('Mật khẩu tối đa 72 byte UTF-8')) }]}>
              <Input.Password maxLength={72} autoComplete="current-password" />
            </Form.Item>
            <Form.Item
              label="Mật khẩu mới"
              name="newPassword"
              extra={PASSWORD_REQUIREMENTS_MESSAGE}
              dependencies={['currentPassword']}
              rules={[
                { required: true, message: 'Nhập mật khẩu mới' },
                {
                  validator: (_, value: string) =>
                    !value || meetsPasswordRequirements(value)
                      ? Promise.resolve()
                      : Promise.reject(new Error(PASSWORD_REQUIREMENTS_MESSAGE)),
                },
                { max: 72, message: 'Mật khẩu tối đa 72 ký tự' },
                {
                  validator: (_, value: string) =>
                    !value || isAtMostUtf8Bytes(value, 72)
                      ? Promise.resolve()
                      : Promise.reject(new Error('Mật khẩu tối đa 72 byte UTF-8')),
                },
                ({ getFieldValue }) => ({
                  validator: (_, value: string) =>
                    !value || value !== getFieldValue('currentPassword')
                      ? Promise.resolve()
                      : Promise.reject(new Error('Mật khẩu mới phải khác mật khẩu hiện tại')),
                }),
              ]}
            >
              <Input.Password maxLength={72} autoComplete="new-password" />
            </Form.Item>
            <Form.Item
              label="Xác nhận mật khẩu mới"
              name="confirmPassword"
              dependencies={['newPassword']}
              rules={[
                { required: true, message: 'Nhập lại mật khẩu mới' },
                ({ getFieldValue }) => ({
                  validator(_, value) {
                    if (!value || getFieldValue('newPassword') === value) {
                      return Promise.resolve()
                    }
                    return Promise.reject(new Error('Mật khẩu xác nhận không khớp.'))
                  },
                }),
              ]}
            >
              <Input.Password maxLength={72} autoComplete="new-password" />
            </Form.Item>
            <Button type="primary" htmlType="submit" block loading={loading} className="mt-2!">Đổi mật khẩu</Button>
          </Form>
          <div className="text-center mt-4"><Link to="/" className="text-teal-700! hover:text-teal-800! dark:text-teal-400! dark:hover:text-teal-300!">Quay lại trang chủ</Link></div>
        </Card>
      </div>
    </AppShell>
  )
}
