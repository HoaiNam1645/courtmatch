import { logout as logoutApi } from '../api/auth'

const CACHED_USER_KEY = 'courtly_cached_user'
const RECOVERY_STORAGE_KEY = 'courtly_password_recovery'
const PENDING_VERIFICATION_KEY = 'courtly_pending_verification'
const PENDING_BOOKING_STORAGE_KEY = 'courtly_pending_booking'
const LEGACY_STORAGE_KEYS = {
  auth: 'badcourt_fake_user',
  recovery: 'badcourt_password_recovery',
  pendingBooking: 'badcourt_pending_booking',
}

export function readCachedUser() {
  try {
    const savedUser = window.localStorage.getItem(CACHED_USER_KEY)
    return savedUser ? JSON.parse(savedUser) : null
  } catch {
    return null
  }
}

export function saveCachedUser(user) {
  try {
    window.localStorage.setItem(CACHED_USER_KEY, JSON.stringify(user))
  } catch {
    // The current session still works when private browsing blocks storage.
  }
  window.dispatchEvent(new Event('courtly-auth-change'))
}

export function clearCachedUser() {
  try {
    window.localStorage.removeItem(CACHED_USER_KEY)
    window.localStorage.removeItem(LEGACY_STORAGE_KEYS.auth)
    window.localStorage.removeItem('courtly_fake_user')
  } catch {
    // Clearing the in-memory session is sufficient when storage is unavailable.
  }
  window.dispatchEvent(new Event('courtly-auth-change'))
}

export async function signOut() {
  await logoutApi()
  clearCachedUser()
}

export function readPendingBooking() {
  try {
    const value = window.sessionStorage.getItem(PENDING_BOOKING_STORAGE_KEY)
      ?? window.sessionStorage.getItem(LEGACY_STORAGE_KEYS.pendingBooking)
    return value ? JSON.parse(value) : null
  } catch {
    return null
  }
}

export function savePendingBooking(booking) {
  try {
    window.sessionStorage.setItem(PENDING_BOOKING_STORAGE_KEY, JSON.stringify(booking))
  } catch {
    // The checkout page will simply ask the user to select the slot again.
  }
}

export function clearPendingBooking() {
  try {
    window.sessionStorage.removeItem(PENDING_BOOKING_STORAGE_KEY)
    window.sessionStorage.removeItem(LEGACY_STORAGE_KEYS.pendingBooking)
  } catch {
    // A completed request must not fail only because storage is unavailable.
  }
}

export function saveRecoveryRequest(request) {
  window.sessionStorage.setItem(RECOVERY_STORAGE_KEY, JSON.stringify(request))
}

export function readRecoveryRequest() {
  try {
    const value = window.sessionStorage.getItem(RECOVERY_STORAGE_KEY)
      ?? window.sessionStorage.getItem(LEGACY_STORAGE_KEYS.recovery)
    return value ? JSON.parse(value) : null
  } catch {
    return null
  }
}

export function clearRecoveryRequest() {
  try {
    window.sessionStorage.removeItem(RECOVERY_STORAGE_KEY)
    window.sessionStorage.removeItem(LEGACY_STORAGE_KEYS.recovery)
  } catch {
    // Nothing else is required when storage is unavailable.
  }
}

export function savePendingVerification(state) {
  try {
    window.sessionStorage.setItem(PENDING_VERIFICATION_KEY, JSON.stringify(state))
  } catch {
    // The verification page can ask for the email again.
  }
}

export function readPendingVerification() {
  try {
    const value = window.sessionStorage.getItem(PENDING_VERIFICATION_KEY)
    return value ? JSON.parse(value) : null
  } catch {
    return null
  }
}

export function clearPendingVerification() {
  try {
    window.sessionStorage.removeItem(PENDING_VERIFICATION_KEY)
  } catch {
    // The completed flow must not fail only because storage is unavailable.
  }
}

export function maskRecoveryDestination(method, destination) {
  if (!destination) return method === 'phone' ? '09•• ••• ••88' : 'n•••@email.com'
  if (method === 'phone') {
    const digits = destination.replace(/\D/g, '')
    return digits.length > 4 ? `${digits.slice(0, 2)}•• ••• ••${digits.slice(-2)}` : destination
  }

  const [name, domain] = destination.split('@')
  if (!domain) return destination
  return `${name.slice(0, 1)}${'•'.repeat(Math.max(3, name.length - 1))}@${domain}`
}

const PENDING_PARTNER_STORAGE_KEY = 'courtly_pending_partner'
/** Đánh đôi đủ 4 người: người đặt mời tối đa 3 người chơi cùng. */
export const MAX_PENDING_PARTNERS = 3

/**
 * Người chơi cùng đã chọn cho lần đặt sân tới (B5, tối đa 3 người), giữ cho tới khi đặt xong hoặc bỏ chọn.
 * Dữ liệu cũ lưu một người ({ userId, name }) vẫn đọc được.
 */
export function readPendingPartners() {
  try {
    const value = JSON.parse(window.sessionStorage.getItem(PENDING_PARTNER_STORAGE_KEY) ?? 'null')
    if (!value) return []
    return (Array.isArray(value) ? value : [value]).filter((item) => item?.userId).slice(0, MAX_PENDING_PARTNERS)
  } catch {
    return []
  }
}

function writePendingPartners(partners) {
  try {
    if (partners.length === 0) window.sessionStorage.removeItem(PENDING_PARTNER_STORAGE_KEY)
    else window.sessionStorage.setItem(PENDING_PARTNER_STORAGE_KEY, JSON.stringify(partners))
  } catch {
    // Không lưu được thì người chơi vẫn đặt sân bình thường, chỉ không ghi nhớ người chơi cùng.
  }
}

/** Thêm một người chơi cùng; trả về danh sách mới. Đã đủ 3 người hoặc đã có thì không thêm. */
export function savePendingPartner(partner) {
  const current = readPendingPartners()
  if (current.some((item) => item.userId === partner.userId) || current.length >= MAX_PENDING_PARTNERS) return current
  const next = [...current, partner]
  writePendingPartners(next)
  return next
}

export function removePendingPartner(userId) {
  const next = readPendingPartners().filter((item) => item.userId !== userId)
  writePendingPartners(next)
  return next
}

export function clearPendingPartner() {
  try {
    window.sessionStorage.removeItem(PENDING_PARTNER_STORAGE_KEY)
  } catch {
    // Bỏ qua: xóa không được thì lần sau banner sẽ hiện lại và người chơi tự bỏ chọn.
  }
}
