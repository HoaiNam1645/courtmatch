import { request } from './client'

function toPartner(candidate) {
  return {
    id: candidate.userId,
    fullName: candidate.fullName,
    avatarUrl: candidate.avatarUrl ?? null,
    playingStyle: candidate.playingStyle ?? null,
    preferredPlayType: candidate.preferredPlayType ?? null,
    ratingScore: Number(candidate.ratingScore),
    ratingLabel: candidate.ratingLabel,
    totalMatches: candidate.totalMatches,
    provisional: Boolean(candidate.provisional),
    ratingGap: Number(candidate.ratingGap),
    skillSimilarity: Number(candidate.skillSimilarity),
    distanceKm: Number(candidate.distanceKm),
    locationCompatibility: Number(candidate.locationCompatibility),
    timeCompatibility: Number(candidate.timeCompatibility),
    styleCompatibility: Number(candidate.styleCompatibility),
    availableFrom: candidate.availableFrom,
    availableUntil: candidate.availableUntil,
    totalScore: candidate.totalScore == null ? null : Number(candidate.totalScore),
    confidence: candidate.confidence == null ? null : Number(candidate.confidence),
    confidenceLabel: candidate.confidenceLabel ?? null,
    reasons: candidate.reasons ?? [],
    scoringSource: candidate.scoringSource ?? 'baseline',
    sourceLabel: candidate.sourceLabel ?? 'Gợi ý theo công thức',
    listId: candidate.listId ?? null,
  }
}

/** 2.2.20-2.2.27: backend loc ung vien va tinh cac diem tuong thich. */
export async function searchPartners({
  preferredLocationId,
  date,
  time,
  durationMinutes,
  maxRatingDifference,
  page = 0,
  size = 12,
  listId = null,
}) {
  const search = new URLSearchParams({
    preferredLocationId,
    scheduledAt: `${date}T${time}:00+07:00`,
    durationMinutes: String(durationMinutes),
    maxRatingDifference: String(maxRatingDifference),
    page: String(page),
    size: String(size),
  })
  // Trang sau của cùng một lần tìm gửi lại listId để dùng đúng một model và thứ tự (2.2.29).
  if (listId) search.set('listId', listId)
  const data = await request(`/api/v1/partners/search?${search.toString()}`)
  return {
    partners: data.content.map(toPartner),
    page: data.page,
    size: data.size,
    totalElements: data.totalElements,
    totalPages: data.totalPages,
    listId: data.content[0]?.listId ?? listId,
  }
}

/** 2.2.36: danh sách phân trang các kết nối đối tác đang hoạt động. */
export async function getPartnerConnections({ page = 0, size = 20 } = {}) {
  const search = new URLSearchParams({ page: String(page), size: String(size) })
  const data = await request(`/api/v1/partners/connections?${search.toString()}`)
  return {
    ...data,
    content: data.content.map((item) => ({
      id: item.connectionId,
      partnerId: item.partnerId,
      fullName: item.fullName,
      avatarUrl: item.avatarUrl ?? null,
      playingStyle: item.playingStyle ?? null,
      preferredPlayType: item.preferredPlayType ?? null,
      connectedAt: item.connectedAt,
      gender: item.gender ?? null,
    })),
  }
}

/** Góp ý #2/#3 — hủy kết nối đối tác, bắt buộc lý do (5–300 ký tự); người còn lại được báo kèm lý do. */
export async function removePartnerConnection(partnerId, reason) {
  return request(`/api/v1/partners/connections/${partnerId}/remove`, { method: 'POST', body: { reason: reason.trim() } })
}
