/** Đặt sân: 2.1.28 tạo đơn, 2.1.29/2.1.30 xem, 2.1.31 huỷ, 2.1.32 lịch sử. */

import { request } from './client'

/** Nhãn tiếng Việt cho một bước trong timeline (2.1.30). */
const STATUS_LABEL = {
  pending_owner_confirmation: 'Đã gửi yêu cầu, chờ chủ sân duyệt',
  awaiting_payment: 'Chủ sân đã duyệt, chờ thanh toán',
  confirmed: 'Đã xác nhận đặt sân',
  rejected: 'Chủ sân đã từ chối',
  cancelled: 'Đã huỷ đặt sân',
  completed: 'Đã chơi xong',
  expired: 'Đã hết hạn',
  disputed: 'Đang tranh chấp',
  refunded: 'Đã hoàn tiền',
}

function minutesBetween(startTime, endTime) {
  if (!startTime || !endTime) return 0
  return Math.round((new Date(endTime).getTime() - new Date(startTime).getTime()) / 60000)
}

function toUiBooking(booking) {
  const first = (booking.items ?? [])[0]
  return {
    id: booking.id,
    bookingCode: booking.bookingCode,
    status: booking.status,
    totalAmount: Number(booking.totalAmount ?? 0),
    // Voucher (B4): giá gốc giữ nguyên, người chơi trả phần sau giảm.
    discountAmount: Number(booking.discountAmount ?? 0),
    payableAmount: Number(booking.payableAmount ?? booking.totalAmount ?? 0),
    voucherCode: booking.voucherCode ?? null,
    // S5: đối tác B và trạng thái trả lời (invited, accepted, declined); viewerRole cho biết người xem là người đặt hay B.
    // Tối đa 3 người chơi cùng (đánh đôi), mỗi người trả lời riêng; theo thứ tự mời.
    partners: (booking.partners ?? []).map((partner) => ({
      id: partner.id,
      fullName: partner.fullName,
      status: partner.status ?? 'accepted',
      respondedAt: partner.respondedAt ?? null,
      declineReason: partner.declineReason ?? '',
    })),
    viewerRole: booking.viewerRole ?? 'booker',
    bookerName: booking.bookerName ?? '',
    note: booking.note ?? '',
    expiresAt: booking.expiresAt ?? null,
    confirmedAt: booking.confirmedAt ?? null,
    cancelledAt: booking.cancelledAt ?? null,
    cancellationReason: booking.cancellationReason ?? '',
    createdAt: booking.createdAt,
    // Server quyết định có huỷ được không; giao diện không tự suy từ trạng thái.
    cancellable: Boolean(booking.cancellable),
    // S4: được hủy không và được hoàn bao nhiêu nếu hủy ngay lúc này (server tính).
    cancellation: booking.cancellation ? {
      cancellable: Boolean(booking.cancellation.cancellable),
      reason: booking.cancellation.reason ?? '',
      paid: Boolean(booking.cancellation.paid),
      paidAmount: Number(booking.cancellation.paidAmount ?? 0),
      refundPercent: Number(booking.cancellation.refundPercent ?? 0),
      refundAmount: Number(booking.cancellation.refundAmount ?? 0),
      fullRefundUntil: booking.cancellation.fullRefundUntil ?? null,
      cancelUntil: booking.cancellation.cancelUntil ?? null,
    } : null,
    // 2.3.85: báo cáo vấn đề về đơn; server quyết định có báo cáo được không (đúng trạng thái, còn hạn, chưa có báo cáo đang xử lý).
    canReportIssue: Boolean(booking.canReportIssue),
    reportDeadline: booking.reportDeadline ?? null,
    // 2.3.87: chủ sân đã xác nhận nhận tiền nên người chơi tick được yêu cầu hoàn tiền.
    canRequestRefund: Boolean(booking.canRequestRefund),
    dispute: booking.dispute ? { id: booking.dispute.id, status: booking.dispute.status, category: booking.dispute.category, createdAt: booking.dispute.createdAt, ownerResponseDeadline: booking.dispute.ownerResponseDeadline ?? null } : null,
    // Các trường dẫn xuất để phần hiển thị không phải tự tính.
    startTime: first?.startTime ?? null,
    endTime: first?.endTime ?? null,
    durationMinutes: minutesBetween(first?.startTime, first?.endTime),
    // Người chơi trả trực tiếp cho chủ sân; Courtly không thu hoặc giữ khoản này.
    price: Number(booking.totalAmount ?? 0),
    court: first ? { id: first.courtId, name: first.courtName } : null,
    venue: {
      id: booking.venue.id,
      slug: booking.venue.slug,
      name: booking.venue.name,
      address: booking.venue.address ?? '',
      phone: booking.venue.phone ?? '',
      latitude: booking.venue.latitude == null ? null : Number(booking.venue.latitude),
      longitude: booking.venue.longitude == null ? null : Number(booking.venue.longitude),
      image: booking.venue.coverImageUrl ?? null,
    },
    items: (booking.items ?? []).map((item) => ({
      id: item.id,
      courtId: item.courtId,
      courtName: item.courtName,
      startTime: item.startTime,
      endTime: item.endTime,
      price: Number(item.price ?? 0),
      status: item.status,
    })),
    // `oldStatus` vắng mặt ở bước đầu tiên vì API lược bỏ trường null.
    statusHistory: (booking.statusHistory ?? []).map((change) => ({
      oldStatus: change.oldStatus ?? null,
      newStatus: change.newStatus,
      reason: change.reason ?? '',
      bySystem: Boolean(change.bySystem),
      createdAt: change.createdAt,
    })),
    // Timeline dựng sẵn cho phần hiển thị (2.1.30).
    history: (booking.statusHistory ?? []).map((change) => ({
      status: change.newStatus,
      label: STATUS_LABEL[change.newStatus] ?? change.newStatus,
      reason: change.reason ?? '',
      bySystem: Boolean(change.bySystem),
      createdAt: change.createdAt,
    })),
  }
}

function toUiSummary(booking) {
  return {
    id: booking.id,
    bookingCode: booking.bookingCode,
    status: booking.status,
    totalAmount: Number(booking.totalAmount ?? 0),
    venueId: booking.venueId,
    venueSlug: booking.venueSlug,
    venueName: booking.venueName,
    venueAddress: booking.venueAddress ?? '',
    venueImage: booking.venueCoverImageUrl ?? null,
    courtName: booking.courtName ?? '',
    durationMinutes: minutesBetween(booking.startTime, booking.endTime),
    startTime: booking.startTime ?? null,
    endTime: booking.endTime ?? null,
    expiresAt: booking.expiresAt ?? null,
    createdAt: booking.createdAt,
    // 2.3.77: đánh giá sân của chính người đặt; canReview do server quyết định (đã hoàn thành, chưa đánh giá, còn hạn).
    review: booking.review ? { id: booking.review.id, rating: Number(booking.review.rating), comment: booking.review.comment ?? '', status: booking.review.status, locked: Boolean(booking.review.locked) } : null,
    canReview: Boolean(booking.canReview),
    reviewDeadline: booking.reviewDeadline ?? null,
    viewerRole: booking.viewerRole ?? 'booker',
    bookerName: booking.bookerName ?? '',
    // Người chơi cùng chưa từ chối, kèm trạng thái trả lời.
    partners: (booking.partners ?? []).map((partner) => ({ id: partner.id, fullName: partner.fullName, status: partner.status })),
  }
}

/**
 * 2.1.28 — tạo yêu cầu đặt sân.
 *
 * Chỉ gửi lựa chọn, **không gửi số tiền**. Server tính lại từ court_price_rules
 * và kiểm tra lại khung giờ còn trống.
 */
export async function createBooking({ courtId, startTime, durationMinutes, note, voucherCode, partnerUserIds = [] }) {
  const data = await request('/api/v1/bookings', {
    method: 'POST',
    body: { courtId, startTime, durationMinutes, note: note || null, voucherCode: voucherCode || null, partnerUserIds },
  })
  return toUiBooking(data)
}

/** 2.1.32 — lịch sử đặt sân theo tab và từ khoá. */
export async function fetchBookings({ tab = 'all', q = '', page = 0, size = 20 } = {}) {
  const search = new URLSearchParams({ tab, page: String(page), size: String(size) })
  if (q.trim()) search.set('q', q.trim())

  const data = await request(`/api/v1/bookings?${search.toString()}`)
  return {
    bookings: data.content.map(toUiSummary),
    page: data.page,
    totalElements: data.totalElements,
    totalPages: data.totalPages,
  }
}

/** 2.1.29, 2.1.30 — chi tiết đơn kèm timeline trạng thái. */
export async function fetchBookingDetail(bookingId) {
  return toUiBooking(await request(`/api/v1/bookings/${encodeURIComponent(bookingId)}`))
}

/** 2.1.31 — huỷ đặt sân. */
export async function cancelBooking(bookingId, reason) {
  const data = await request(`/api/v1/bookings/${encodeURIComponent(bookingId)}/cancel`, {
    method: 'POST',
    body: { reason },
  })
  return toUiBooking(data)
}

/** S5 — đối tác B trả lời lời mời chơi cùng. */
export async function respondAsPartner(bookingId, { join, reason = '' }) {
  return toUiBooking(await request(`/api/v1/bookings/${encodeURIComponent(bookingId)}/partner-response`, {
    method: 'POST',
    body: { join, reason: reason.trim() || null },
  }))
}

export const PARTNER_STATUS_LABEL = {
  invited: 'Chờ trả lời',
  accepted: 'Sẽ chơi cùng',
  declined: 'Không tham gia',
}

/** "B (Đã tham gia), C (Chờ trả lời)" — danh sách người chơi cùng kèm trạng thái, dùng ở danh sách và màn chủ sân. */
export function partnersText(partners = []) {
  return partners.map((partner) => `${partner.fullName} (${PARTNER_STATUS_LABEL[partner.status] ?? partner.status})`).join(', ')
}
