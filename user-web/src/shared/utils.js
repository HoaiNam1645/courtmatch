export function classNames(...items) {
  return items.filter(Boolean).join(' ')
}

export function searchMatches(item, value) {
  const keyword = value.trim().toLowerCase()
  if (!keyword) return true
  return [item.name, item.address].some((text) => text.toLowerCase().includes(keyword))
}

export function formatCurrency(value) {
  if (value === null || value === undefined) return 'Miễn phí'
  return `${Number(value).toLocaleString('vi-VN')}đ`
}

/** "14:05, 29/11" theo giờ Việt Nam; dùng cho hạn xử lý ngắn (trong vài ngày tới). */
export function formatShortDeadline(value) {
  const parts = Object.fromEntries(new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Ho_Chi_Minh', hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit', hour12: false,
  }).formatToParts(new Date(value)).map((part) => [part.type, part.value]))
  return `${parts.hour}:${parts.minute}, ${parts.day}/${parts.month}`
}
