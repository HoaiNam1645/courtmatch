/**
 * Quay lại trang đang xem sau khi đăng nhập: link đăng nhập mang `?next=<đường dẫn>`.
 * Chỉ nhận đường dẫn nội bộ (bắt đầu bằng một dấu "/") để không bị lợi dụng chuyển hướng ra trang ngoài.
 */
const AUTH_PAGES = ['/login', '/register', '/forgot-password', '/reset-password']

export function safeNextPath(raw) {
  if (typeof raw !== 'string' || !raw.startsWith('/') || raw.startsWith('//') || raw.includes('\\')) return null
  if (AUTH_PAGES.some((page) => raw === page || raw.startsWith(`${page}/`) || raw.startsWith(`${page}?`))) return null
  return raw
}

/** Link đăng nhập quay lại `path` (mặc định trang hiện tại). */
export function loginHref(path = `${window.location.pathname}${window.location.search}${window.location.hash}`) {
  const next = safeNextPath(path)
  return next && next !== '/' ? `/login?next=${encodeURIComponent(next)}` : '/login'
}

/** Trang mở sau khi đăng nhập: trang đang xem nếu thuộc khu vực của vai trò, không thì trang chủ của vai trò. */
export function pathAfterLogin(next, homePath, { isAdmin, isOwner, passwordChangeRequired }) {
  const target = safeNextPath(next)
  if (!target) return homePath
  if (passwordChangeRequired) return homePath
  if (target.startsWith('/admin')) return isAdmin ? target : homePath
  if (target.startsWith('/owner')) return isOwner ? target : homePath
  // Quản trị viên và chủ sân dùng khu riêng; trang người chơi chỉ mở lại cho tài khoản người chơi.
  return isAdmin || isOwner ? homePath : target
}
