import { useState } from 'react'
import { useAutoRefresh } from '../../../hooks/useAutoRefresh'
import { Check, CircleAlert, CreditCard, History, FileText, MapPin, Navigation, Phone } from 'lucide-react'
import { cancelBooking as cancelBookingApi, PARTNER_STATUS_LABEL, respondAsPartner as respondAsPartnerApi } from '../../../api/bookings'
import { DISPUTE_STATUS_LABEL } from '../../../api/bookingDisputes'
import { AppHeader, BottomNav } from '../../../app/AppLayout'
import { useBookingDetail } from '../../../hooks/useBookingDetail'
import { useBookingPayment } from '../../../hooks/useBookingPayment'
import { classNames, formatCurrency, formatShortDeadline } from '../../../shared/utils'
import { isHeldForCash } from '../../../api/payments'
import { RefundPanel } from '../../disputes/RefundPanel'
import { PageBackLink, ProfileEmptyState, ProfileSectionTitle } from '../../profile/components/ProfileUi'
import { BookingEmptyState } from '../components/BookingEmptyState'

const bookingStatusMeta = {
  pending_owner_confirmation: { label: 'Chờ chủ sân duyệt', className: 'bg-amber-100 text-amber-700' },
  awaiting_payment: { label: 'Chờ thanh toán', className: 'bg-orange-100 text-orange-700' },
  confirmed: { label: 'Đã xác nhận', className: 'bg-emerald-100 text-emerald-700' },
  rejected: { label: 'Đã từ chối', className: 'bg-red-100 text-red-700' },
  cancelled: { label: 'Đã hủy', className: 'bg-red-100 text-red-700' },
  completed: { label: 'Đã hoàn thành', className: 'bg-sky-100 text-sky-700' },
  expired: { label: 'Đã hết hạn', className: 'bg-stone-200 text-stone-600' },
  disputed: { label: 'Đang tranh chấp', className: 'bg-amber-100 text-amber-800' },
  refunded: { label: 'Đã hoàn tiền', className: 'bg-violet-100 text-violet-700' },
}

function BookingStatusBadge({ status }) {
  const meta = bookingStatusMeta[status] ?? bookingStatusMeta.pending_owner_confirmation
  return <span className={classNames('inline-flex rounded-full px-3 py-1.5 text-xs font-bold', meta.className)}>{meta.label}</span>
}

function formatBookingDate(value) {
  return new Intl.DateTimeFormat('vi-VN', { weekday: 'long', day: '2-digit', month: '2-digit', year: 'numeric' }).format(new Date(value))
}

function formatBookingTime(value) {
  return new Intl.DateTimeFormat('vi-VN', { hour: '2-digit', minute: '2-digit', hour12: false }).format(new Date(value))
}

/** S4: chính sách hủy của chính booking này, nói bằng số và mốc giờ cụ thể. */
function cancelPolicyText(cancellation) {
  if (!cancellation) return 'Bạn có thể hủy trước giờ chơi.'
  const until = cancellation.cancelUntil ? ` Hủy được tới ${formatShortDeadline(cancellation.cancelUntil)}.` : ''
  if (!cancellation.paid) return `Bạn chưa thanh toán nên hủy không mất tiền.${until}`
  const full = cancellation.fullRefundUntil ? `Hoàn 100% nếu hủy trước ${formatShortDeadline(cancellation.fullRefundUntil)}, sau đó hoàn 50%.` : ''
  return `${full}${until} Chủ sân hoàn tiền trực tiếp cho bạn.`
}

function cancelRefundSummary(cancellation) {
  if (!cancellation?.paid) return 'Bạn chưa thanh toán, hủy không mất tiền.'
  return `Bạn sẽ được hoàn ${formatCurrency(cancellation.refundAmount)} (${cancellation.refundPercent}% số đã trả). Chủ sân hoàn trực tiếp cho bạn; bạn xác nhận khi nhận được tiền.`
}

const ACTIVE_STATUSES = ['pending_owner_confirmation', 'awaiting_payment', 'confirmed']

/**
 * S5: khối "Chơi cùng". Người đặt thấy đối tác và trạng thái trả lời; đối tác B thấy lời mời và trả lời tham gia hay không.
 */
function PartnerStatusChip({ status, testId = 'partner-status' }) {
  return <span className={classNames('rounded-full px-2.5 py-1 text-xs font-bold', status === 'accepted' ? 'bg-emerald-100 text-emerald-700' : status === 'declined' ? 'bg-stone-200 text-stone-600' : 'bg-amber-100 text-amber-800')} data-testid={testId}>{PARTNER_STATUS_LABEL[status] ?? status}</span>
}

/**
 * S5 + đánh đôi: người đặt thấy từng người chơi cùng (tối đa 3) và trạng thái trả lời; người được mời thấy ai mời,
 * ai chơi cùng, tự trả lời phần của mình. Tiền sân chia đều cho người đặt và những người chưa từ chối.
 */
function PartnerSection({ booking, user, onChanged }) {
  const [declining, setDeclining] = useState(false)
  const [reason, setReason] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const isPartner = booking.viewerRole === 'partner'
  const me = isPartner ? booking.partners.find((partner) => partner.id === user?.id) : null
  const myStatus = me?.status
  const others = booking.partners.filter((partner) => partner.id !== me?.id)
  const active = booking.partners.filter((partner) => partner.status !== 'declined')
  const players = 1 + active.length
  const canRespond = isPartner && me && ACTIVE_STATUSES.includes(booking.status) && new Date(booking.startTime) > new Date()
  const mates = isPartner ? [booking.bookerName, ...others.filter((partner) => partner.status !== 'declined').map((partner) => partner.fullName)] : active.map((partner) => partner.fullName)
  const mateText = mates.join(', ')

  async function respond(join) {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      const updated = await respondAsPartnerApi(booking.id, { join, reason: join ? '' : reason })
      if (join) onChanged(updated)
      else window.location.href = '/bookings'
    } catch (failure) {
      setError(failure?.message ?? 'Không gửi được trả lời, vui lòng thử lại.')
      setBusy(false)
    }
  }

  return (
    <section className="rounded-xl border border-emerald-100 bg-white p-5 shadow-[0_12px_34px_rgba(24,65,44,0.08)]" data-testid="detail-partner">
      <ProfileSectionTitle icon={FileText} eyebrow="Chơi cùng" title={isPartner ? `${booking.bookerName} mời bạn chơi cùng` : `Chơi cùng ${booking.partners.length} người`} />
      {isPartner && (
        <p className="mt-3 flex flex-wrap items-center gap-2 text-sm font-medium text-stone-600">
          <PartnerStatusChip status={myStatus} />
          {myStatus === 'accepted' && <span>Bạn đã nhận lời chơi cùng.</span>}
          {others.filter((partner) => partner.status !== 'declined').length > 0 && <span data-testid="partner-others">Cùng chơi: {others.filter((partner) => partner.status !== 'declined').map((partner) => partner.fullName).join(', ')}.</span>}
        </p>
      )}
      {!isPartner && (
        <ul className="mt-3 grid gap-2" data-testid="partner-list">
          {booking.partners.map((partner) => (
            <li key={partner.id} className="flex flex-wrap items-center gap-2 text-sm font-medium text-stone-600" data-testid={`partner-row-${partner.id}`}>
              <span className="font-semibold text-emerald-950">{partner.fullName}</span>
              <PartnerStatusChip status={partner.status} />
              {partner.status === 'invited' && <span>Đang chờ trả lời.</span>}
              {partner.status === 'declined' && <span>Không tham gia{partner.declineReason ? `: ${partner.declineReason}` : '.'}</span>}
            </li>
          ))}
        </ul>
      )}
      {(!isPartner || myStatus !== 'declined') && active.length > 0 && booking.status !== 'cancelled' && booking.payableAmount > 0 && (
        <div className="mt-4 rounded-lg bg-emerald-50 p-4 ring-1 ring-emerald-100" data-testid="partner-share">
          <p className="flex justify-between text-sm font-medium text-stone-600"><span>Tiền sân phải trả</span><span className="font-semibold text-emerald-950">{formatCurrency(booking.payableAmount)}</span></p>
          <p className="mt-2 flex justify-between text-sm font-medium text-stone-600"><span>Chia đều {players} người, mỗi người</span><span className="font-semibold text-emerald-700" data-testid="partner-share-amount">{formatCurrency(Math.ceil(booking.payableAmount / players))}</span></p>
          <p className="mt-2 text-xs font-medium leading-5 text-stone-500">{isPartner
            ? `${booking.bookerName} thanh toán toàn bộ cho chủ sân. Phần của bạn, mọi người tự chuyển cho nhau; Courtly không thu hộ.`
            : `Bạn thanh toán toàn bộ cho chủ sân. Phần của ${mateText}, mọi người tự chuyển cho nhau; Courtly không thu hộ.`}</p>
        </div>
      )}
      {canRespond && myStatus === 'invited' && !declining && (
        <div className="mt-4 flex flex-wrap gap-3">
          <button type="button" disabled={busy} className="h-11 rounded-lg bg-emerald-700 px-5 text-sm font-semibold text-white disabled:opacity-60" data-testid="partner-join" onClick={() => respond(true)}>Tham gia</button>
          <button type="button" disabled={busy} className="h-11 rounded-lg border border-stone-200 px-5 text-sm font-semibold text-stone-600" data-testid="partner-decline-open" onClick={() => setDeclining(true)}>Không tham gia</button>
        </div>
      )}
      {canRespond && myStatus === 'accepted' && !declining && (
        <button type="button" className="mt-4 h-10 rounded-lg border border-stone-200 px-4 text-xs font-semibold text-stone-600" data-testid="partner-decline-open" onClick={() => setDeclining(true)}>Không tham gia nữa</button>
      )}
      {declining && (
        <div className="mt-4 grid gap-3">
          <label className="block text-sm font-semibold text-stone-700">Lý do (không bắt buộc)
            <textarea className="mt-2 w-full rounded-lg border border-stone-200 p-3 text-sm outline-none focus:border-emerald-500" rows={2} maxLength={300} value={reason} onChange={(event) => setReason(event.target.value)} data-testid="partner-decline-reason" />
          </label>
          <div className="flex flex-wrap gap-3">
            <button type="button" disabled={busy} className="h-11 rounded-lg bg-red-600 px-5 text-sm font-semibold text-white disabled:opacity-60" data-testid="partner-decline" onClick={() => respond(false)}>Xác nhận không tham gia</button>
            <button type="button" className="h-11 rounded-lg border border-stone-200 px-5 text-sm font-semibold text-stone-600" onClick={() => setDeclining(false)}>Quay lại</button>
          </div>
        </div>
      )}
      {error && <p className="mt-3 text-xs font-semibold text-red-600" role="alert">{error}</p>}
      {booking.status === 'completed' && (isPartner ? myStatus === 'accepted' : active.length > 0) && <a className="mt-4 inline-flex h-10 items-center rounded-lg bg-emerald-700 px-4 text-sm font-semibold text-white" href={`/matches/new?booking=${booking.id}`} data-testid="detail-record-match">Ghi kết quả trận với {mateText}</a>}
      {booking.status !== 'completed' && active.length > 0 && (!isPartner || myStatus !== 'declined') && <p className="mt-3 text-sm font-medium text-stone-500">Sau khi chơi xong, mọi người có thể ghi kết quả trận cùng nhau{players === 4 ? ' (trận đôi đủ 4 người)' : ''}.</p>}
    </section>
  )
}

function BookingDetailPage({ bookingId, user, onLogout }) {
  const { status, booking, error, notFound, setBooking, reload, refresh } = useBookingDetail(bookingId)
  // Góp ý #12: chủ sân duyệt, xác nhận thu tiền, đối tác trả lời... trang tự cập nhật.
  useAutoRefresh(refresh)
  // S5: đối tác B chỉ xem, không thanh toán thay người đặt.
  const paymentLookup = useBookingPayment(bookingId, booking?.status === 'awaiting_payment' && booking?.viewerRole !== 'partner')
  const [showCancelModal, setShowCancelModal] = useState(false)
  const [cancelReason, setCancelReason] = useState('Thay đổi kế hoạch cá nhân')
  const [cancelling, setCancelling] = useState(false)
  const [cancelError, setCancelError] = useState('')

  if (!user) return <ProfileEmptyState />

  if (status === 'loading') {
    return (
      <main className="min-h-screen bg-[#f4f7f1] pb-24">
        <AppHeader user={user} onLogout={onLogout} />
        <section className="mx-auto max-w-[1100px] px-4 py-10">
          <div className="grid gap-4">
            <div className="h-24 animate-pulse rounded-xl bg-emerald-100/70" />
            <div className="h-56 animate-pulse rounded-xl bg-emerald-100/50" />
          </div>
        </section>
      </main>
    )
  }

  if (status === 'error') {
    return (
      <main className="min-h-screen bg-[#f4f7f1] pb-24">
        <AppHeader user={user} onLogout={onLogout} />
        <section className="mx-auto max-w-[900px] px-4 py-10">
          <BookingEmptyState
            title={notFound ? 'Không tìm thấy booking' : 'Không tải được booking'}
            description={notFound ? 'Booking có thể đã bị xoá hoặc không thuộc về tài khoản này.' : error}
            actionLabel="Xem lịch sử đặt sân"
            actionHref="/bookings"
          />
          {!notFound && (
            <div className="mt-5 text-center">
              <button className="h-11 rounded-lg bg-emerald-700 px-6 text-sm font-semibold text-white" onClick={reload}>
                Thử lại
              </button>
            </div>
          )}
        </section>
      </main>
    )
  }

  const venue = booking.venue
  const court = booking.court
  // Server quyết định có huỷ được không, giao diện không tự suy từ trạng thái.
  const canCancel = booking.cancellable

  async function handleCancel() {
    if (cancelling) return
    setCancelling(true)
    setCancelError('')
    try {
      setBooking(await cancelBookingApi(bookingId, cancelReason))
      setShowCancelModal(false)
    } catch (submitError) {
      setCancelError(submitError?.message ?? 'Không huỷ được, vui lòng thử lại.')
    } finally {
      setCancelling(false)
    }
  }


  const directionsHref = `https://www.google.com/maps/dir/?api=1&destination=${venue.latitude},${venue.longitude}`
  return (
    <main className="min-h-screen bg-[linear-gradient(145deg,#eef8f2,#f9faf6)] pb-24 text-emerald-950">
      <AppHeader user={user} onLogout={onLogout} />
      <section className="mx-auto max-w-[1100px] px-4 py-7 md:px-6 md:py-10">
        <PageBackLink href="/bookings" label="Về lịch sử đặt sân" />
        <div className="mt-6 flex flex-wrap items-start justify-between gap-4"><div><p className="text-xs font-bold uppercase tracking-[0.15em] text-emerald-600">Chi tiết booking</p><h1 className="mt-2 text-3xl font-semibold">{booking.bookingCode}</h1><p className="mt-2 text-sm font-medium text-stone-500">Tạo lúc {new Date(booking.createdAt).toLocaleString('vi-VN')}</p></div><BookingStatusBadge status={booking.status} /></div>

        <div className="mt-7 grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_360px]">
          <div className="grid gap-6">
            <section className="rounded-xl border border-emerald-100 bg-white p-5 shadow-[0_12px_34px_rgba(24,65,44,0.08)]">
              <ProfileSectionTitle icon={History} eyebrow="Trạng thái" title="Tiến trình đặt sân" />
              <div className="mt-6 grid gap-0">{booking.history.map((item, index) => <div key={`${item.status}-${item.createdAt}`} className="grid grid-cols-[28px_1fr] gap-3"><div className="flex flex-col items-center"><span className="grid size-7 place-items-center rounded-full bg-emerald-700 text-white"><Check className="size-4" /></span>{index < booking.history.length - 1 && <span className="min-h-10 w-px flex-1 bg-emerald-200" />}</div><div className="pb-6"><p className="text-sm font-semibold">{item.label}</p>{item.reason && <p className="mt-1 text-xs font-medium text-stone-500">{item.reason}</p>}<p className="mt-1 text-xs font-medium text-stone-400">{new Date(item.createdAt).toLocaleString('vi-VN')}{item.bySystem && ' · hệ thống'}</p></div></div>)}</div>
            </section>

            <section className="overflow-hidden rounded-xl border border-emerald-100 bg-white shadow-[0_12px_34px_rgba(24,65,44,0.08)]">
              <img className="h-48 w-full object-cover" src={venue.image} alt={venue.name} />
              <div className="p-5"><h2 className="text-xl font-semibold">{venue.name}</h2><p className="mt-2 flex gap-2 text-sm font-medium leading-6 text-stone-500"><MapPin className="mt-0.5 size-4 shrink-0 text-emerald-600" />{venue.address}</p><div className="mt-5 grid gap-3 sm:grid-cols-3">{[[court.name, 'Sân con'], [formatBookingDate(booking.startTime), 'Ngày chơi'], [`${formatBookingTime(booking.startTime)} - ${formatBookingTime(booking.endTime)}`, `${booking.durationMinutes} phút`]].map(([value, label]) => <div key={label} className="rounded-lg bg-emerald-50/70 p-3 ring-1 ring-emerald-100"><p className="text-xs font-medium text-stone-400">{label}</p><p className="mt-1 text-sm font-semibold">{value}</p></div>)}</div><div className="mt-5 flex flex-wrap gap-3"><a className="flex h-10 items-center gap-2 rounded-lg bg-emerald-700 px-4 text-xs font-semibold text-white" href={directionsHref} target="_blank" rel="noreferrer"><Navigation className="size-4" />Chỉ đường</a><a className="flex h-10 items-center gap-2 rounded-lg border border-emerald-100 px-4 text-xs font-semibold text-emerald-700" href={`tel:${venue.phone}`}><Phone className="size-4" />Gọi sân</a></div></div>
            </section>

            {booking.partners.length > 0 && <PartnerSection booking={booking} user={user} onChanged={setBooking} />}

            {booking.note && <section className="rounded-xl border border-emerald-100 bg-white p-5 shadow-[0_12px_34px_rgba(24,65,44,0.08)]"><ProfileSectionTitle icon={FileText} eyebrow="Ghi chú" title="Yêu cầu với sân" /><p className="mt-4 text-sm font-medium leading-6 text-stone-600">{booking.note}</p></section>}
          </div>

          <aside className="grid gap-6 lg:sticky lg:top-20">
            <section className="rounded-xl border border-emerald-100 bg-white p-5 shadow-[0_12px_34px_rgba(24,65,44,0.08)]"><ProfileSectionTitle icon={CreditCard} eyebrow="Thanh toán" title="Chi tiết chi phí" /><div className="mt-5 grid gap-3 text-sm font-medium text-stone-500"><p className="flex justify-between"><span>Tiền sân</span><span className="font-semibold text-emerald-950">{formatCurrency(booking.price)}</span></p>{booking.discountAmount > 0 && <p className="flex justify-between" data-testid="detail-discount"><span>Voucher {booking.voucherCode}</span><span className="font-semibold text-emerald-700">-{formatCurrency(booking.discountAmount)}</span></p>}<p className="flex justify-between border-t border-emerald-100 pt-3"><span className="font-semibold text-emerald-950">Tổng cộng</span><span className="text-lg font-semibold text-emerald-700" data-testid="detail-payable">{formatCurrency(booking.payableAmount)}</span></p>{booking.discountAmount > 0 && <p className="text-xs font-medium text-stone-500">Courtly chịu phần giảm của voucher; chủ sân vẫn nhận đủ giá sân.</p>}</div>{booking.status === 'pending_owner_confirmation' && (
              <div className="mt-4 rounded-lg bg-amber-50 p-3 ring-1 ring-amber-100"><p className="text-xs font-semibold text-amber-800">Chờ chủ sân duyệt</p><p className="mt-1 text-xs font-medium leading-5 text-amber-700">Chủ sân đang kiểm tra lịch. Thông tin thanh toán sẽ xuất hiện sau khi yêu cầu được chấp nhận.</p>{booking.expiresAt && <p className="mt-2 text-xs font-semibold leading-5 text-amber-800" data-testid="owner-deadline">Hạn chủ sân phản hồi: {formatShortDeadline(booking.expiresAt)}. Quá hạn, yêu cầu tự hủy và bạn sẽ được báo.</p>}</div>
            )}{booking.status === 'awaiting_payment' && booking.viewerRole !== 'partner' && (
              <div className="mt-4 rounded-lg bg-amber-50 p-3 ring-1 ring-amber-100" data-testid="detail-awaiting-payment">
                <p className="text-xs font-semibold text-amber-800">{isHeldForCash(paymentLookup.payment) ? 'Đã giữ chỗ, trả tiền mặt tại sân' : 'Chờ thanh toán'}</p>
                <p className="mt-1 text-xs font-medium leading-5 text-amber-700">
                  {isHeldForCash(paymentLookup.payment)
                    ? `Trả ${formatCurrency(booking.payableAmount)} cho chủ sân khi tới sân. Chủ sân sẽ xác nhận đã thu trên hệ thống.`
                    : booking.expiresAt
                      ? `Chuyển khoản cho chủ sân trước ${formatShortDeadline(booking.expiresAt)}, hoặc chọn trả tiền mặt tại sân để giữ chỗ.`
                      : 'Đang chờ chủ sân xác nhận khoản thanh toán.'}
                </p>
                {paymentLookup.status === 'success' && paymentLookup.payment && (
                  <a className="mt-3 flex h-11 w-full items-center justify-center gap-2 rounded-lg bg-emerald-700 px-4 text-sm font-semibold text-white" href={`/payments/${paymentLookup.payment.id}`}>
                    <CreditCard className="size-4" />Xem hướng dẫn thanh toán
                  </a>
                )}
                {paymentLookup.status === 'loading' && <p className="mt-3 text-xs font-semibold text-amber-800">Đang tải hướng dẫn thanh toán...</p>}
                {paymentLookup.status === 'error' && (
                  <div className="mt-3">
                    <p className="text-xs font-medium text-red-600">{paymentLookup.error}</p>
                    <button type="button" className="mt-2 h-9 rounded-lg border border-amber-300 px-3 text-xs font-semibold text-amber-800" onClick={paymentLookup.reload}>Thử lại</button>
                  </div>
                )}
              </div>
            )}</section>
            {booking.dispute && (
              <section className="rounded-xl border border-amber-200 bg-amber-50 p-5" data-testid="detail-dispute">
                <p className="text-sm font-semibold text-amber-900">Báo cáo của bạn đang được xử lý</p>
                <p className="mt-2 text-xs font-medium leading-5 text-amber-800" data-testid="detail-dispute-status">{DISPUTE_STATUS_LABEL[booking.dispute.status] ?? booking.dispute.status}{booking.dispute.status === 'awaiting_owner_response' && booking.dispute.ownerResponseDeadline ? ` · chủ sân giải trình trước ${new Date(booking.dispute.ownerResponseDeadline).toLocaleString('vi-VN')}` : ''}</p>
                <a className="mt-3 inline-flex h-10 items-center rounded-lg border border-amber-400 bg-white px-4 text-xs font-semibold text-amber-900" href={`/bao-cao/${booking.dispute.id}`} data-testid="detail-dispute-open">Xem báo cáo</a>
              </section>
            )}
            {booking.canReportIssue && (
              <section className="rounded-xl border border-stone-200 bg-white p-5" data-testid="detail-report">
                <p className="text-sm font-semibold text-emerald-950">Gặp vấn đề với đơn này?</p>
                <p className="mt-2 text-xs font-medium leading-5 text-stone-500">Báo cáo sân đóng cửa, sân khác mô tả, chủ sân tự huỷ hoặc bị thu thêm tiền. Bạn báo cáo được đến {booking.reportDeadline ? new Date(booking.reportDeadline).toLocaleDateString('vi-VN') : 'hết hạn'}.</p>
                <a className="mt-4 flex h-11 w-full items-center justify-center rounded-lg border border-amber-300 bg-amber-50 text-sm font-semibold text-amber-900" href={`/bookings/${booking.id}/bao-cao`} data-testid="detail-report-open">Báo cáo vấn đề</a>
              </section>
            )}
            {canCancel && (
              <section className="rounded-xl border border-red-100 bg-white p-5" data-testid="cancel-policy">
                <p className="text-sm font-semibold text-red-700">Bạn cần thay đổi kế hoạch?</p>
                <p className="mt-2 text-xs font-medium leading-5 text-stone-600">{cancelPolicyText(booking.cancellation)}</p>
                <button className="mt-4 h-11 w-full rounded-lg border border-red-200 text-sm font-semibold text-red-600" onClick={() => setShowCancelModal(true)}>Hủy đặt sân</button>
              </section>
            )}
            {!canCancel && booking.cancellation?.reason && ['pending_owner_confirmation', 'awaiting_payment', 'confirmed'].includes(booking.status) && (
              <section className="rounded-xl border border-stone-200 bg-white p-5" data-testid="cancel-blocked">
                <p className="text-sm font-semibold text-stone-700">Không hủy được lúc này</p>
                <p className="mt-2 text-xs font-medium leading-5 text-stone-500">{booking.cancellation.reason}</p>
              </section>
            )}
            {booking.status === 'cancelled' && <section className="rounded-xl border border-red-100 bg-red-50 p-5"><p className="text-sm font-semibold text-red-700">Booking đã hủy</p><p className="mt-2 text-xs font-medium leading-5 text-red-600">Lý do: {booking.cancellationReason}</p></section>}
            {booking.status === 'cancelled' && booking.viewerRole !== 'partner' && <RefundPanel bookingId={booking.id} role="player" onOpen={(url) => window.open(url, '_blank', 'noopener')} />}
          </aside>
        </div>
      </section>

      {showCancelModal && <div className="fixed inset-0 z-[1200] grid place-items-center bg-emerald-950/50 p-4 backdrop-blur-sm" onMouseDown={() => setShowCancelModal(false)}><section className="w-full max-w-md rounded-xl bg-white p-6 shadow-2xl" onMouseDown={(event) => event.stopPropagation()}><span className="grid size-12 place-items-center rounded-full bg-red-50 text-red-600"><CircleAlert className="size-6" /></span><h2 className="mt-5 text-xl font-semibold">Xác nhận hủy đặt sân?</h2><p className="mt-2 text-sm font-medium leading-6 text-stone-500">Thao tác này không thể hoàn tác.</p><p className="mt-3 rounded-lg bg-amber-50 px-3 py-2 text-sm font-semibold leading-6 text-amber-900 ring-1 ring-amber-100" data-testid="cancel-refund-summary">{cancelRefundSummary(booking.cancellation)}</p><label className="mt-5 block"><span className="text-sm font-semibold">Lý do hủy</span><select className="mt-2.5 h-12 w-full rounded-lg border border-stone-200 px-3 text-sm outline-none" value={cancelReason} onChange={(event) => setCancelReason(event.target.value)}><option>Thay đổi kế hoạch cá nhân</option><option>Đặt nhầm ngày hoặc giờ</option><option>Muốn chọn sân khác</option><option>Lý do khác</option></select></label>{cancelError && <p className="mt-4 rounded-md border border-red-200 bg-red-50 px-3 py-2 text-xs font-medium text-red-700">{cancelError}</p>}<div className="mt-6 grid grid-cols-2 gap-3"><button type="button" className="h-11 rounded-lg border border-stone-200 text-sm font-semibold text-stone-600" onClick={() => setShowCancelModal(false)}>Giữ booking</button><button type="button" disabled={cancelling} className="h-11 rounded-lg bg-red-600 text-sm font-semibold text-white disabled:cursor-not-allowed disabled:opacity-60" onClick={handleCancel}>{cancelling ? 'Đang huỷ...' : 'Xác nhận hủy'}</button></div></section></div>}
      <BottomNav activeLabel="Tài khoản" />
    </main>
  )
}

export default BookingDetailPage
