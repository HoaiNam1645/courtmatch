import { useState } from 'react'
import { ArrowLeft, Eye, EyeOff, Mail } from 'lucide-react'
import { ApiError } from '../../../api/client'
import { login as loginApi } from '../../../api/auth'
import { homePathFor, isAdmin, isOwner } from '../../../shared/roles'
import { pathAfterLogin } from '../../../shared/loginRedirect'
import { saveCachedUser, savePendingVerification } from '../../../shared/session'
import { FieldError, FormAlert } from '../../../shared/FormFeedback'

function LoginPage() {
  const [showPassword, setShowPassword] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [formError, setFormError] = useState('')
  const [fieldErrors, setFieldErrors] = useState({})

  async function handleLogin(event) {
    event.preventDefault()
    if (submitting) return

    const formData = new FormData(event.currentTarget)
    // Chỉ đăng nhập bằng email; API vẫn nhận trường emailOrPhone.
    const emailOrPhone = formData.get('courtly_login_email')?.toString().trim() ?? ''
    const password = formData.get('courtly_login_password')?.toString() ?? ''

    // Kiểm tra phía client chỉ để báo sớm; backend vẫn kiểm tra lại toàn bộ.
    const nextFieldErrors = {}
    if (!emailOrPhone) {
      nextFieldErrors.emailOrPhone = 'Vui lòng nhập email'
    }
    if (!password) nextFieldErrors.password = 'Vui lòng nhập mật khẩu'
    if (Object.keys(nextFieldErrors).length > 0) {
      setFieldErrors(nextFieldErrors)
      setFormError('')
      return
    }

    setSubmitting(true)
    setFormError('')
    setFieldErrors({})

    try {
      const user = await loginApi({ emailOrPhone, password })
      saveCachedUser(user)
      // Quay lại trang đang xem trước khi đăng nhập (vd đang chọn giờ ở trang sân hoặc ở bước xác nhận đặt sân).
      const next = new URLSearchParams(window.location.search).get('next')
      window.location.href = pathAfterLogin(next, homePathFor(user), { isAdmin: isAdmin(user), isOwner: isOwner(user), passwordChangeRequired: user.passwordChangeRequired })
    } catch (error) {
      if (error instanceof ApiError) {
        // Tài khoản đã đăng ký nhưng chưa xác minh email: đưa thẳng sang màn hình
        // nhập mã thay vì báo lỗi rồi bỏ mặc người dùng không biết làm gì tiếp.
        if (error.code === 'EMAIL_NOT_VERIFIED') {
          savePendingVerification({ email: emailOrPhone, sentAt: 0, resendAfterSeconds: 0 })
          window.location.href = '/register/verify'
          return
        }
        setFieldErrors(error.fieldErrors ?? {})
        setFormError(error.message)
      } else {
        setFormError('Đã có lỗi xảy ra, vui lòng thử lại.')
      }
      setSubmitting(false)
    }
  }

  return (
    <main className="login-bg relative min-h-screen overflow-hidden px-4 pb-8 pt-6 text-emerald-950 sm:px-6">
      <header className="relative z-10 flex items-center justify-center">
        <a
          href="/"
          className="absolute left-0 top-0 grid size-8 place-items-center text-white sm:left-5"
          aria-label="Quay lại trang chủ"
        >
          <ArrowLeft className="size-6 stroke-[3]" />
        </a>
        <h1 className="text-[20px] font-semibold leading-8 text-white">Đăng nhập</h1>
      </header>

      <section className="relative z-10 mx-auto flex min-h-[calc(100svh-64px)] max-w-[600px] flex-col items-center justify-start pt-[96px]">
        <div className="w-full">
          <div className="overflow-hidden rounded-md bg-white shadow-[0_18px_44px_rgba(4,72,42,0.24)]">
            <form className="grid gap-6 px-6 pb-8 pt-9 sm:px-7" autoComplete="off" onSubmit={handleLogin}>
              <label className="block">
                <span className="text-[18px] font-semibold text-[#0c5130]">Email của bạn? (*)</span>
                <div className="mt-3 flex h-[48px] items-center gap-3 rounded-md border border-stone-300 bg-white px-4 focus-within:border-emerald-700">
                  <Mail className="size-4 text-[#0c5130]" />
                  <input
                    className="min-w-0 flex-1 text-base font-normal text-stone-800 outline-none placeholder:text-stone-400"
                    placeholder="name@email.com"
                    name="courtly_login_email"
                    type="email"
                    autoComplete="off"
                  />
                </div>
                <FieldError message={fieldErrors.emailOrPhone} />
              </label>

              <label className="block">
                <span className="text-[18px] font-semibold text-[#0c5130]">Mật khẩu (*)</span>
                <div className="mt-3 flex h-[50px] items-center gap-3 rounded-md border border-stone-300 bg-white px-4 focus-within:border-emerald-700">
                  <input
                    className="min-w-0 flex-1 text-base font-normal text-stone-800 outline-none placeholder:text-stone-400"
                    placeholder="Nhập mật khẩu (*)"
                    name="courtly_login_password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="new-password"
                  />
                  <button
                    type="button"
                    className="grid size-9 place-items-center text-[#0b7b47]"
                    onClick={() => setShowPassword((current) => !current)}
                    aria-label={showPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                  >
                    {showPassword ? <EyeOff className="size-5" /> : <Eye className="size-5" />}
                  </button>
                </div>
                <FieldError message={fieldErrors.password} />
              </label>

              <FormAlert message={formError} />

              <button
                type="submit"
                disabled={submitting}
                className="mt-1 h-[50px] rounded-md bg-[#04793f] text-base font-semibold uppercase tracking-normal text-white hover:bg-[#046d39] disabled:cursor-not-allowed disabled:opacity-60"
              >
                {submitting ? 'Đang đăng nhập...' : 'Đăng nhập'}
              </button>

              <div className="text-center text-sm font-normal text-[#0c5130]">
                <span>Bạn quên mật khẩu? </span>
                <a className="font-semibold underline underline-offset-2" href="/forgot-password">
                  Quên mật khẩu
                </a>
              </div>
            </form>
          </div>

          <p className="mt-7 text-center text-base font-normal text-white">
            Bạn chưa có tài khoản?{' '}
            <a className="font-semibold" href="/register">
              Đăng ký
            </a>
          </p>

          <div className="mt-6 grid gap-6">
            {/* 2.3.1 — chủ sân dùng chung form này với tài khoản do quản trị viên cấp. */}
            <p className="login-owner-banner flex min-h-[76px] items-center justify-center rounded-md border border-[#e4b02d] bg-white px-5 text-center text-base leading-7 text-[#c98a12]">
              Bạn là CHỦ SÂN? Đăng nhập bằng tài khoản do quản trị viên Courtly cấp
              <br />
              để vào trang quản lý sân cầu lông.
            </p>
          </div>
        </div>
      </section>
    </main>
  )
}

export default LoginPage
