import { ArrowLeft, UserRound } from 'lucide-react'
import { AppHeader, BottomNav } from '../../../app/AppLayout'
import { loginHref } from '../../../shared/loginRedirect'
import { classNames } from '../../../shared/utils'

function ProfileSectionTitle({ icon: Icon, eyebrow, title, action, href }) {
  const actionClass = 'text-xs font-semibold text-emerald-700 hover:text-emerald-900'
  return (
    <div className="flex items-start justify-between gap-4">
      <div className="flex items-start gap-3">
        <span className="grid size-10 shrink-0 place-items-center rounded-lg bg-emerald-50 text-emerald-700 ring-1 ring-emerald-100">
          <Icon className="size-5" />
        </span>
        <div>
          <p className="text-[11px] font-bold uppercase tracking-[0.15em] text-emerald-600">{eyebrow}</p>
          <h2 className="mt-1 text-lg font-semibold text-emerald-950">{title}</h2>
        </div>
      </div>
      {action && (href ? <a className={actionClass} href={href}>{action}</a> : <span className={actionClass}>{action}</span>)}
    </div>
  )
}

function PageBackLink({ href, label = 'Quay lại', tone = 'light' }) {
  return (
    <a
      href={href}
      className={classNames(
        'inline-flex h-10 items-center gap-2 rounded-lg px-3.5 text-sm font-semibold transition',
        tone === 'dark'
          ? 'border border-white/18 bg-white/10 text-white backdrop-blur hover:bg-white/16'
          : 'border border-emerald-100 bg-white text-emerald-800 shadow-sm hover:bg-emerald-50',
      )}
    >
      <ArrowLeft className="size-4" />
      {label}
    </a>
  )
}

/** Lời nhắc đăng nhập theo trang đang mở; đăng nhập xong quay lại đúng trang này. */
const GUEST_GATES = [
  ['/booking', 'Đăng nhập để đặt sân', 'Sân và giờ bạn chọn vẫn được giữ. Đăng nhập xong bạn quay lại ngay bước xác nhận đặt sân.', 'Khám phá'],
  ['/payments', 'Đăng nhập để thanh toán', 'Đăng nhập bằng tài khoản đã đặt sân để xem hướng dẫn thanh toán.', 'Tài khoản'],
  ['/bookings', 'Đăng nhập để xem lịch đặt sân', 'Lịch đặt sân, thanh toán và hoàn tiền của bạn được lưu trong tài khoản Courtly.', 'Tài khoản'],
  ['/bao-cao', 'Đăng nhập để xem báo cáo', 'Báo cáo về đơn đặt sân bạn đã gửi được lưu trong tài khoản Courtly.', 'Tài khoản'],
  ['/matches', 'Đăng nhập để xem trận đấu', 'Ghi kết quả trận, xác nhận và theo dõi Elo cần tài khoản Courtly.', 'Tài khoản'],
  ['/performance', 'Đăng nhập để xem phong độ', 'Elo và thống kê thi đấu được tính từ các trận đã xác nhận của bạn.', 'Tài khoản'],
  ['/partners', 'Đăng nhập để tìm đối tác', 'Gợi ý đối tác dựa trên khu vực, lịch rảnh và trình độ trong hồ sơ của bạn.', 'Đối tác'],
  ['/profile', 'Đăng nhập để xem hồ sơ', 'Thông tin và thiết lập chơi của bạn được lưu trong tài khoản Courtly.', 'Tài khoản'],
]

function ProfileEmptyState() {
  const path = window.location.pathname
  const [, title, description, navLabel] = GUEST_GATES.find(([prefix]) => path === prefix || path.startsWith(`${prefix}/`))
    ?? ['', 'Đăng nhập để tiếp tục', 'Trang này cần tài khoản Courtly.', 'Tài khoản']
  return (
    <main className="min-h-screen bg-[linear-gradient(145deg,#effaf4,#f8faf4)] pb-24 text-emerald-950">
      <AppHeader user={null} />
      <section className="grid place-items-center px-4 py-14 text-center">
        <div className="max-w-md rounded-xl border border-emerald-100 bg-white p-8 shadow-[0_20px_50px_rgba(25,70,48,0.12)]" data-testid="guest-gate">
          <span className="mx-auto grid size-16 place-items-center rounded-full bg-emerald-50 text-emerald-700"><UserRound className="size-8" /></span>
          <h1 className="mt-5 text-2xl font-semibold">{title}</h1>
          <p className="mt-2 text-sm font-medium leading-6 text-stone-500">{description}</p>
          <a className="mt-6 flex h-12 items-center justify-center rounded-lg bg-emerald-700 text-sm font-semibold text-white" href={loginHref()} data-testid="guest-gate-login">Đăng nhập</a>
          <a className="mt-3 inline-flex text-sm font-semibold text-emerald-700 underline" href="/register">Chưa có tài khoản? Đăng ký</a>
        </div>
      </section>
      <BottomNav activeLabel={navLabel} />
    </main>
  )
}

function ProfileLoading({ user, onLogout }) {
  return (
    <main className="min-h-screen bg-[#f4f7f1] pb-24">
      <AppHeader user={user} onLogout={onLogout} />
      <section className="mx-auto max-w-[1100px] px-4 py-14">
        <div className="grid gap-4">
          <div className="h-32 animate-pulse rounded-xl bg-emerald-100/70" />
          <div className="h-24 animate-pulse rounded-xl bg-emerald-100/50" />
          <div className="h-24 animate-pulse rounded-xl bg-emerald-100/40" />
        </div>
      </section>
    </main>
  )
}

function ProfileLoadError({ user, onLogout, message, onRetry }) {
  return (
    <main className="min-h-screen bg-[#f4f7f1] pb-24">
      <AppHeader user={user} onLogout={onLogout} />
      <section className="mx-auto max-w-[680px] px-4 py-16 text-center">
        <h2 className="text-xl font-semibold text-emerald-950">Không tải được hồ sơ</h2>
        <p className="mt-3 text-sm font-medium text-stone-600">{message}</p>
        <button className="mt-6 h-11 rounded-lg bg-emerald-700 px-6 text-sm font-semibold text-white" onClick={onRetry}>Thử lại</button>
      </section>
    </main>
  )
}

export { PageBackLink, ProfileEmptyState, ProfileLoadError, ProfileLoading, ProfileSectionTitle }
