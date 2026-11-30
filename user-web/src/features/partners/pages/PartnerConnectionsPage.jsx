import { ProfileEmptyState } from '../../profile/ProfilePages'
import { MAX_PENDING_PARTNERS, readPendingBooking, readPendingPartners, savePendingPartner } from '../../../shared/session'
import { useState } from 'react'
import { ArrowLeft, ArrowRight, CheckCircle2, LoaderCircle, RefreshCw, Search, Swords, UserMinus, Users } from 'lucide-react'
import { removePartnerConnection } from '../../../api/partners'
import { AppHeader, BottomNav } from '../../../app/AppLayout'
import { usePartnerConnections } from '../../../hooks/usePartnerConnections'
import { formatPartnerRequestTime } from '../partnerRequestUi'

const styleLabels = { attacking: 'Thiên công', balanced: 'Cân bằng', defensive: 'Phòng thủ' }
const playTypeLabels = { single: 'Đánh đơn', double: 'Đánh đôi', mixed: 'Đôi nam nữ' }

/** Góp ý #2/#3 — hủy kết nối: bắt buộc lý do, nói rõ hệ quả trước khi xác nhận. */
function RemoveConnectionDialog({ partner, onClose, onRemoved }) {
  const [reason, setReason] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function submit(event) {
    event.preventDefault()
    const trimmed = reason.trim()
    if (trimmed.length < 5) return setError('Vui lòng nhập lý do (ít nhất 5 ký tự).')
    setBusy(true)
    setError('')
    try {
      await removePartnerConnection(partner.partnerId, trimmed)
      onRemoved()
    } catch (failure) {
      setError(failure?.fieldErrors?.reason ?? failure?.message ?? 'Không hủy được kết nối, vui lòng thử lại.')
      setBusy(false)
    }
  }
  return (
    <div className="fixed inset-0 z-50 grid place-items-center bg-emerald-950/50 p-4" role="dialog" aria-modal="true" aria-label={`Hủy kết nối với ${partner.fullName}`}>
      <form onSubmit={submit} noValidate className="w-full max-w-md rounded-2xl bg-white p-5 shadow-2xl" data-testid="remove-connection-dialog">
        <h2 className="text-lg font-semibold">Hủy kết nối với {partner.fullName}?</h2>
        <p className="mt-2 text-sm leading-6 text-stone-600">{partner.fullName} sẽ nhận thông báo (kèm email) với lý do bạn nhập. Hai bạn không còn trong danh sách đối tác của nhau; trận ghi từ booking chỉ chọn được đối tác đang kết nối. Bạn vẫn có thể tìm và gửi lời mời ghép cặp lại sau.</p>
        <label className="mt-4 block text-sm font-semibold">Lý do <span className="text-red-600">*</span>
          <textarea className="mt-2 min-h-24 w-full rounded-lg border border-stone-200 p-3 text-sm font-normal" maxLength={300} value={reason} onChange={(event) => { setReason(event.target.value); setError('') }} placeholder="Ví dụ: Mình chuyển chỗ ở, không chơi khu vực này nữa" data-testid="remove-connection-reason" aria-invalid={Boolean(error)} />
        </label>
        {error && <p className="mt-2 text-sm font-semibold text-red-700" role="alert">{error}</p>}
        <div className="mt-4 flex justify-end gap-2">
          <button type="button" className="h-10 rounded-lg border border-stone-200 px-4 text-sm font-semibold text-stone-600" disabled={busy} onClick={onClose}>Giữ kết nối</button>
          <button type="submit" className="h-10 rounded-lg bg-red-600 px-4 text-sm font-semibold text-white disabled:opacity-60" disabled={busy} data-testid="remove-connection-confirm">{busy ? 'Đang hủy...' : 'Hủy kết nối'}</button>
        </div>
      </form>
    </div>
  )
}

function PartnerConnectionsPage({ user, onLogout }) {
  const connections = usePartnerConnections()
  const [removing, setRemoving] = useState(null)
  const [notice, setNotice] = useState('')
  const [pending, setPending] = useState(() => readPendingPartners())
  const [added, setAdded] = useState(null)
  // Đánh đôi: thêm tối đa 3 người chơi cùng; người đầu tiên chuyển ngay sang chọn sân như trước.
  const bookTogether = (partner) => {
    const next = savePendingPartner({ userId: partner.partnerId, name: partner.fullName })
    setPending(next)
    if (next.length <= 1) {
      window.location.href = '/#venues'
      return
    }
    setAdded(next)
  }
  if (!user) return <ProfileEmptyState />
  return (
    <main className="min-h-screen bg-[radial-gradient(circle_at_88%_4%,rgba(190,242,100,0.24),transparent_24%),linear-gradient(145deg,#edf8f2,#fbfcf8)] pb-24 text-emerald-950">
      <AppHeader user={user} onLogout={onLogout} />
      <section className="bg-emerald-950 px-4 pb-20 pt-9 text-white md:px-6"><div className="mx-auto max-w-[1080px]"><a href="/partners" className="inline-flex items-center gap-2 text-xs font-semibold text-emerald-100/70"><ArrowLeft className="size-4" />Về tìm đối tác</a><div className="mt-7 flex flex-wrap items-end justify-between gap-5"><div><p className="text-xs font-bold uppercase tracking-[0.16em] text-lime-300">Kết nối đã xác nhận</p><h1 className="mt-3 text-4xl font-semibold tracking-tight">Đối tác của bạn</h1><p className="mt-3 max-w-xl text-sm leading-6 text-emerald-100/70">Chỉ hiển thị những lời mời đã được chấp nhận và kết nối vẫn đang hoạt động.</p></div><a href="/partners" className="inline-flex h-11 items-center gap-2 rounded-xl bg-lime-300 px-5 text-sm font-semibold text-emerald-950"><Search className="size-4" />Tìm đối tác mới</a><a href="/partners/double-teams" data-testid="open-double-teams" className="inline-flex h-11 items-center gap-2 rounded-xl border border-lime-300 px-5 text-sm font-semibold text-lime-300"><Swords className="size-4" />Chia đội đôi</a></div></div></section>
      <section className="mx-auto -mt-10 max-w-[1080px] px-4 md:px-6">
        <div className="flex items-center justify-between rounded-2xl border border-emerald-100 bg-white p-5 shadow-[0_18px_45px_rgba(20,70,48,0.12)]"><div><p className="text-xs font-bold uppercase tracking-[0.12em] text-emerald-600">Mạng lưới chơi cầu</p><p className="mt-1 text-lg font-semibold">{connections.totalElements} đối tác đang hoạt động</p></div><a href="/partners/requests" className="text-xs font-semibold text-emerald-700">Quản lý lời mời</a></div>
        {added && (
          <div role="status" className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-lime-300 bg-lime-50 p-3 text-sm font-semibold text-emerald-900" data-testid="pending-partner-added">
            <span>Đã chọn chơi cùng {added.map((item) => item.name).join(', ')} ({added.length}/{MAX_PENDING_PARTNERS} người{added.length === MAX_PENDING_PARTNERS ? ', đủ đánh đôi' : ''}).</span>
            <a href={readPendingBooking() ? '/booking/checkout' : '/#venues'} className="inline-flex h-9 items-center rounded-lg bg-emerald-700 px-4 text-xs font-semibold text-white" data-testid="pending-partner-continue">{readPendingBooking() ? 'Quay lại xác nhận đặt sân' : 'Chọn sân'}</a>
          </div>
        )}
        {notice && <p role="status" className="mt-4 flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 p-3 text-sm font-semibold text-emerald-800" data-testid="connection-notice"><CheckCircle2 className="size-4 shrink-0" />{notice}</p>}
        {connections.status === 'loading' && <div className="mt-5 grid min-h-56 place-items-center rounded-2xl border border-emerald-100 bg-white"><div className="text-center"><LoaderCircle className="mx-auto size-8 animate-spin text-emerald-600" /><p className="mt-3 text-sm font-semibold">Đang tải đối tác...</p></div></div>}
        {connections.status === 'error' && <div className="mt-5 grid min-h-56 place-items-center rounded-2xl border border-red-100 bg-white p-6 text-center"><div><p className="text-sm font-semibold text-red-700">{connections.error}</p><button type="button" onClick={() => connections.load(connections.page)} className="mt-4 inline-flex h-10 items-center gap-2 rounded-xl bg-emerald-700 px-4 text-xs font-semibold text-white"><RefreshCw className="size-4" />Thử lại</button></div></div>}
        {connections.status === 'empty' && <div className="mt-5 grid min-h-56 place-items-center rounded-2xl border border-dashed border-emerald-200 bg-white/75 p-6 text-center"><div><Users className="mx-auto size-9 text-emerald-300" /><p className="mt-3 text-sm font-semibold">Bạn chưa có đối tác đã kết nối</p><p className="mt-1 text-xs text-stone-500">Tìm người phù hợp và gửi lời mời để bắt đầu.</p></div></div>}
        {connections.status === 'success' && <div className="mt-5 grid gap-4 sm:grid-cols-2">{connections.data.map((partner) => <article key={partner.id} className="relative overflow-hidden rounded-2xl border border-emerald-100 bg-white p-5 shadow-[0_10px_30px_rgba(30,70,48,0.06)]"><div className="absolute right-0 top-0 size-24 rounded-bl-full bg-lime-100/70" /><div className="relative flex items-start gap-4">{partner.avatarUrl ? <img src={partner.avatarUrl} alt="" className="size-14 rounded-2xl object-cover" /> : <span className="grid size-14 shrink-0 place-items-center rounded-2xl bg-emerald-950 text-xl font-semibold text-lime-300">{partner.fullName.slice(0, 1).toUpperCase()}</span>}<div className="min-w-0"><h2 className="truncate text-lg font-semibold">{partner.fullName}</h2><p className="mt-1 text-xs font-medium text-stone-400">Kết nối {formatPartnerRequestTime(partner.connectedAt)}</p></div></div><div className="relative mt-5 flex flex-wrap gap-2"><span className="rounded-full bg-emerald-50 px-3 py-1.5 text-xs font-semibold text-emerald-700">{styleLabels[partner.playingStyle] ?? 'Chưa chọn phong cách'}</span><span className="rounded-full bg-lime-100 px-3 py-1.5 text-xs font-semibold text-emerald-800">{playTypeLabels[partner.preferredPlayType] ?? 'Linh hoạt hình thức'}</span></div><a href={`/partners/${partner.partnerId}/reviews`} className="relative mt-5 inline-flex text-xs font-semibold text-emerald-700">Xem đánh giá & nhận xét →</a><button type="button" className="relative mt-4 flex h-10 w-full items-center justify-center rounded-xl border border-emerald-200 bg-white text-sm font-semibold text-emerald-800 hover:bg-emerald-50 disabled:cursor-not-allowed disabled:opacity-60" data-testid={`book-with-${partner.partnerId}`} disabled={pending.some((item) => item.userId === partner.partnerId) || pending.length >= MAX_PENDING_PARTNERS} onClick={() => bookTogether(partner)}>{pending.some((item) => item.userId === partner.partnerId) ? 'Đã chọn chơi cùng' : pending.length > 0 ? `Thêm ${partner.fullName} vào lần đặt sân` : `Đặt sân cùng ${partner.fullName}`}</button><button type="button" className="relative mt-2 flex h-9 w-full items-center justify-center gap-2 rounded-xl text-xs font-semibold text-stone-500 hover:bg-stone-50 hover:text-red-700" data-testid={`remove-${partner.partnerId}`} onClick={() => setRemoving(partner)}><UserMinus className="size-4" />Hủy kết nối</button></article>)}</div>}
        {removing && <RemoveConnectionDialog partner={removing} onClose={() => setRemoving(null)} onRemoved={() => { setNotice(`Đã hủy kết nối với ${removing.fullName}. Người này đã được thông báo.`); setRemoving(null); connections.load(0) }} />}
        {connections.totalPages > 1 && <div className="mt-6 flex items-center justify-center gap-3"><button type="button" aria-label="Trang trước" disabled={connections.page === 0 || connections.status === 'loading'} onClick={() => connections.load(connections.page - 1)} className="grid size-11 place-items-center rounded-xl border border-emerald-200 bg-white text-emerald-700 disabled:opacity-40"><ArrowLeft className="size-4" /></button><span className="min-w-24 text-center text-xs font-semibold text-stone-500">Trang {connections.page + 1}/{connections.totalPages}</span><button type="button" aria-label="Trang sau" disabled={connections.page + 1 >= connections.totalPages || connections.status === 'loading'} onClick={() => connections.load(connections.page + 1)} className="grid size-11 place-items-center rounded-xl border border-emerald-200 bg-white text-emerald-700 disabled:opacity-40"><ArrowRight className="size-4" /></button></div>}
      </section>
      <BottomNav activeLabel="Đối tác" />
    </main>
  )
}

export default PartnerConnectionsPage
