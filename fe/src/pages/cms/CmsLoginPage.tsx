import { AuditOutlined, SafetyOutlined, TeamOutlined } from '@ant-design/icons'
import { Alert, Button, Form, Input } from 'antd'
import { useAppFeedback } from '../../hooks/useAppFeedback'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { cmsLogin } from '../../api/cmsAuth'
import { AuthShell } from '../../components/auth/AuthShell'
import { useCmsAuth } from '../../stores/cmsAuthStore'

interface LoginFormValues {
  email: string
  password: string
}

interface LoginErrorResponse {
  message?: string
  lockedUntil?: string
}

const TRUST_ITEMS = [
  { icon: TeamOutlined, text: 'Quản lý tài khoản và phân quyền người dùng' },
  { icon: AuditOutlined, text: 'Nhật ký thao tác minh bạch, có thể truy vết' },
  { icon: SafetyOutlined, text: 'Truy cập được giám sát theo tiêu chuẩn bảo mật' },
]

/** Thời gian còn lại dạng phút:giây, ví dụ 9:05. */
function formatRemaining(ms: number) {
  const totalSeconds = Math.ceil(ms / 1000)
  const minutes = Math.floor(totalSeconds / 60)
  const seconds = totalSeconds % 60
  return `${minutes}:${seconds.toString().padStart(2, '0')}`
}

export default function CmsLoginPage() {
  const feedback = useAppFeedback()
  const { setUser } = useCmsAuth()
  const navigate = useNavigate()

  const [error, setError] = useState<string | null>(null)
  const [lockedUntil, setLockedUntil] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)
  const [now, setNow] = useState(() => Date.now())

  // Đang bị khoá thì cập nhật đồng hồ mỗi giây để hiện thời gian còn lại.
  useEffect(() => {
    if (!lockedUntil) return
    const timer = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(timer)
  }, [lockedUntil])

  const remainingMs = lockedUntil ? new Date(lockedUntil).getTime() - now : 0
  const locked = remainingMs > 0

  async function onFinish(values: LoginFormValues) {
    setError(null)
    setLockedUntil(null)
    setLoading(true)

    try {
      const user = await cmsLogin(values)

      setUser(user)

      navigate('/cms')
    } catch (err: unknown) {
      const response = (
        err as {
          response?: {
            data?: LoginErrorResponse
          }
        }
      )?.response?.data

      const text = response?.message ?? 'Đăng nhập thất bại, thử lại sau'
      const status = (err as { response?: { status?: number } })?.response?.status
      if (response?.lockedUntil || status === 423) setError(text)
      else feedback.error(text)

      if (response?.lockedUntil) {
        setNow(Date.now())
        setLockedUntil(response.lockedUntil)
      }
    } finally {
      setLoading(false)
    }
  }

  return (
    <AuthShell
      tone="admin"
      title="Cổng quản trị"
      subtitle="Dành cho nhân sự quản trị và biên tập nội dung."
      eyebrow="GastroAI · CMS"
      heroTitle="Không gian quản trị GastroAI"
      heroDescription="Quản lý người dùng, kho tài liệu y khoa và theo dõi hoạt động hệ thống ở một nơi duy nhất."
      trustItems={TRUST_ITEMS}
    >
      {locked ? (
        <Alert
          type="warning"
          message="Tài khoản tạm khoá để bảo vệ bạn"
          description={`Đã nhập sai mật khẩu nhiều lần liên tiếp. Thử lại sau ${formatRemaining(remainingMs)}.`}
          showIcon
          className="mb-4"
        />
      ) : lockedUntil ? (
        <Alert
          type="info"
          message="Đã hết thời gian khoá, bạn có thể đăng nhập lại."
          showIcon
          className="mb-4"
        />
      ) : (
        error && <Alert type="error" message={error} showIcon className="mb-4" />
      )}

      <Form<LoginFormValues>
        layout="vertical"
        onFinish={onFinish}
        disabled={loading}
      >
        <Form.Item
          label="Email"
          name="email"
          rules={[
            { required: true, message: 'Nhập email' },
            { type: 'email', message: 'Email không hợp lệ' },
          ]}
        >
          <Input placeholder="admin@gastroai.vn" />
        </Form.Item>

        <Form.Item
          label="Mật khẩu"
          name="password"
          rules={[
            {
              required: true,
              message: 'Nhập mật khẩu',
            },
          ]}
        >
          <Input.Password />
        </Form.Item>

        <Form.Item>
          <Button
            type="primary"
            htmlType="submit"
            block
            loading={loading}
            disabled={locked}
          >
            Đăng nhập
          </Button>
        </Form.Item>
      </Form>
    </AuthShell>
  )
}
