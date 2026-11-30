import { useEffect, useRef } from 'react'

/** Mặc định kiểm tra lại mỗi 30 giây khi tab đang mở. */
export const AUTO_REFRESH_MS = 30_000

/**
 * Góp ý #12 — trang tự cập nhật trạng thái (chủ sân duyệt, thanh toán, đối thủ xác nhận...) mà không cần F5:
 * tải lại ngầm khi người dùng quay lại tab/cửa sổ và định kỳ khi tab đang hiển thị. Tab ẩn thì không gọi API.
 * `refresh` phải là bản tải lại ngầm (không hiện trạng thái đang tải, giữ dữ liệu cũ nếu lỗi mạng).
 */
export function useAutoRefresh(refresh, { enabled = true, intervalMs = AUTO_REFRESH_MS } = {}) {
  const refreshRef = useRef(refresh)
  useEffect(() => {
    refreshRef.current = refresh
  })

  useEffect(() => {
    if (!enabled) return undefined
    const run = () => {
      if (document.visibilityState === 'visible') refreshRef.current?.()
    }
    const onVisible = () => {
      if (document.visibilityState === 'visible') run()
    }
    document.addEventListener('visibilitychange', onVisible)
    window.addEventListener('focus', run)
    const timer = window.setInterval(run, intervalMs)
    return () => {
      document.removeEventListener('visibilitychange', onVisible)
      window.removeEventListener('focus', run)
      window.clearInterval(timer)
    }
  }, [enabled, intervalMs])
}
