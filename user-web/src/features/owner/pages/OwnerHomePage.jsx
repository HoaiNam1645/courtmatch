import { AlertTriangle, ChevronRight, KeyRound, Mail, Phone } from 'lucide-react'
import { Link } from 'react-router-dom'
import { fetchOwnerOverview } from '../../../api/ownerOverview'
import { useApp } from '../../../app/useApp'
import { useAutoRefresh } from '../../../hooks/useAutoRefresh'
import { useApiResource } from '../../../hooks/useApiResource'
import { classNames } from '../../../shared/utils'
import { OwnerLayout } from '../components/OwnerLayout'
import { OwnerCard } from '../components/OwnerUi'
import { ownerNavigation } from '../ownerNavigation'

/**
 * Việc chủ sân cần xử lý ngay (S1). Mỗi ô dẫn thẳng tới màn xử lý; ô có hạn gấp được tô đỏ.
 * Không gọi khi tài khoản còn phải đổi mật khẩu: lúc đó mọi API chủ sân đều bị chặn.
 */
function OwnerTodo({ enabled }) {
  const { status, data, error, reload, refresh } = useApiResource(() => (enabled ? fetchOwnerOverview() : Promise.resolve(null)), [enabled])
  // Góp ý #12: tự cập nhật khi có thay đổi từ người chơi hoặc quản trị viên, không cần F5.
  useAutoRefresh(refresh)
  if (!enabled) return null
  const items = data ? [
    { key: 'requests', label: 'Yêu cầu đặt sân chờ duyệt', count: data.pendingRequests, urgent: data.expiringRequests, urgentLabel: `${data.expiringRequests} sắp tự hết hạn`, to: '/owner/booking-requests' },
    { key: 'payments', label: 'Thanh toán chờ bạn xác nhận', count: data.paymentsToConfirm, to: '/owner/payments?status=payer_reported' },
    { key: 'disputes', label: 'Báo cáo của khách chờ giải trình', count: data.disputesAwaiting, urgent: data.disputesExpiring, urgentLabel: `${data.disputesExpiring} sắp hết hạn giải trình`, to: '/owner/disputes' },
    { key: 'refunds', label: 'Khoản hoàn tiền bạn cần trả khách', count: data.refundsToPay, to: data.nextRefundRoute },
  ] : []
  const total = items.reduce((sum, item) => sum + item.count, 0)

  return (
    <OwnerCard title="Việc cần xử lý" className="mb-5">
      {status === 'loading' && <div className="h-20 animate-pulse rounded-lg bg-emerald-50" />}
      {status === 'error' && <p className="text-sm font-medium text-red-700" role="alert">{error?.message} <button type="button" className="font-semibold underline" onClick={reload}>Thử lại</button></p>}
      {status === 'success' && total === 0 && <p className="text-sm font-medium text-stone-500" data-testid="owner-todo-empty">Không có việc nào đang chờ bạn. Yêu cầu mới sẽ được báo qua chuông thông báo.</p>}
      {status === 'success' && total > 0 && (
        <div className="grid gap-3 sm:grid-cols-2" data-testid="owner-todo">
          {items.filter((item) => item.count > 0).map((item) => (
            <Link key={item.key} to={item.to} data-testid={`owner-todo-${item.key}`}
              className={classNames('flex items-center justify-between gap-3 rounded-lg border p-4', item.urgent ? 'border-red-200 bg-red-50' : 'border-amber-200 bg-amber-50')}>
              <span className="min-w-0">
                <span className="block text-sm font-semibold text-emerald-950">{item.label}</span>
                {item.urgent > 0 && <span className="mt-1 flex items-center gap-1 text-xs font-semibold text-red-700"><AlertTriangle className="size-3.5" />{item.urgentLabel}</span>}
              </span>
              <span className="flex shrink-0 items-center gap-1 text-2xl font-semibold text-emerald-950" data-testid={`owner-todo-${item.key}-count`}>{item.count}<ChevronRight className="size-4 text-emerald-700" /></span>
            </Link>
          ))}
        </div>
      )}
    </OwnerCard>
  )
}

/** Trang đầu của khu quản lý chủ sân (2.3.1). */
function OwnerHomePage() {
  const { user } = useApp()
  const shortcuts = ownerNavigation.filter((item) => item.to !== '/owner')

  return (
    <OwnerLayout
      eyebrow="Khu quản lý chủ sân"
      title={user ? `Xin chào, ${user.name}` : 'Quản lý sân'}
      description="Quản lý hồ sơ, sân, bảng giá, lịch sân và các yêu cầu đặt sân của bạn."
    >
      <OwnerTodo enabled={Boolean(user) && !user.passwordChangeRequired} />
      <div className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_340px]">
        <OwnerCard title="Chức năng quản lý">
          {shortcuts.length === 0 ? (
            <p className="text-sm font-medium text-stone-500">Các chức năng quản lý sẽ xuất hiện tại đây.</p>
          ) : (
            <div className="grid gap-3 sm:grid-cols-2">
              {shortcuts.map((item) => {
                const Icon = item.icon
                return (
                  <Link key={item.to} to={item.to} className="flex items-center gap-3 rounded-lg border border-emerald-100 bg-emerald-50/50 p-4 text-sm font-semibold text-emerald-900 hover:bg-emerald-50">
                    <span className="grid size-10 place-items-center rounded-lg bg-white text-emerald-700 ring-1 ring-emerald-100"><Icon className="size-5" /></span>
                    {item.label}
                  </Link>
                )
              })}
            </div>
          )}
        </OwnerCard>

        <OwnerCard title="Tài khoản">
          <dl className="grid gap-3 text-sm">
            <div className="flex items-center gap-3"><Mail className="size-4 shrink-0 text-emerald-700" /><dd className="min-w-0 break-all font-medium">{user?.email || 'Chưa có email'}</dd></div>
            <div className="flex items-center gap-3"><Phone className="size-4 shrink-0 text-emerald-700" /><dd className="font-medium">{user?.phone || 'Chưa có số điện thoại'}</dd></div>
          </dl>
          <Link to="/owner/change-password" className="mt-5 inline-flex h-10 items-center gap-2 rounded-lg border border-emerald-200 px-4 text-sm font-semibold text-emerald-800 hover:bg-emerald-50">
            <KeyRound className="size-4" />
            Đổi mật khẩu
          </Link>
        </OwnerCard>
      </div>
    </OwnerLayout>
  )
}

export default OwnerHomePage
