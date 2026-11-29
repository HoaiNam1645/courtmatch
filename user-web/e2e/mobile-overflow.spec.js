import { expect, test } from '@playwright/test'
import { loginByApi, runSql, SEED_ADMIN_EMAIL, SEED_OWNER_EMAIL } from './helpers'

// S11: mọi màn của mọi vai trò vừa màn hình 390px và không hiện mã chức năng nội bộ ("2.3.15 · ..."). Nội dung bị khung giấu đi (overflow hidden) cũng tính là lỗi,
// chỉ bỏ qua vùng cuộn ngang có chủ đích (overflow-x auto/scroll) và ô bản đồ.
const MOBILE = { width: 390, height: 844 }
const PLAYER = 'an.nguyen@example.com'

async function overflowOf(page, route) {
  await page.goto(route)
  // networkidle báo xong trước khi trang tải dữ liệu (mã trang tải lười), nên chờ thêm rồi chờ mạng rảnh lần nữa.
  await page.waitForLoadState('networkidle')
  await page.waitForTimeout(1500)
  await page.waitForLoadState('networkidle')
  return page.evaluate((width) => {
    const culprits = []
    for (const el of document.querySelectorAll('body *')) {
      const box = el.getBoundingClientRect()
      if (!box.width || box.right <= width + 1 || el.closest('.leaflet-container')) continue
      let parent = el.parentElement
      let scroller = false
      while (parent && parent !== document.body) {
        if (/(auto|scroll)/.test(getComputedStyle(parent).overflowX)) { scroller = true; break }
        parent = parent.parentElement
      }
      if (!scroller && el.parentElement.getBoundingClientRect().right <= width + 1) {
        culprits.push(`${el.tagName.toLowerCase()}.${String(el.className).slice(0, 60)} "${(el.innerText || '').slice(0, 30)}"`)
      }
    }
    const featureCode = document.body.innerText.match(/\b2\.[1-3]\.\d{1,3}\b/)
    return { scrollWidth: document.body.scrollWidth, culprits: culprits.slice(0, 3), featureCode: featureCode?.[0] }
  }, MOBILE.width)
}

async function expectFits(page, routes) {
  const problems = []
  for (const route of routes) {
    const result = await overflowOf(page, route)
    if (result.scrollWidth > MOBILE.width + 1 || result.culprits.length) problems.push(`${route} (${result.scrollWidth}px): ${result.culprits.join(' | ')}`)
    if (result.featureCode) problems.push(`${route}: hiện mã chức năng ${result.featureCode}`)
  }
  expect(problems, problems.join('\n')).toEqual([])
}

test.describe('S11 mọi màn vừa điện thoại', () => {
  test.use({ viewport: MOBILE })
  test.setTimeout(240000)

  test('khách', async ({ page }) => {
    await expectFits(page, ['/', '/login', '/register', '/register/verify', '/forgot-password', '/uu-dai', '/san/san-cau-long-hai-chau', '/ban-do', '/bookings', '/partners'])
  })

  test('người chơi', async ({ page }) => {
    await loginByApi(page, PLAYER)
    const booking = runSql(`SELECT b.id FROM bookings b JOIN users u ON u.id = b.user_id WHERE u.email = '${PLAYER}' ORDER BY b.created_at DESC LIMIT 1`)
    await expectFits(page, ['/', '/ban-do', '/bookings', ...(booking ? [`/bookings/${booking}`] : []), '/matches', '/matches/new', '/notifications',
      '/partners', '/partners/connections', '/partners/double-teams', '/partners/requests', '/performance', '/profile', '/profile/edit',
      '/profile/preferences', '/uu-dai', '/san/san-cau-long-hai-chau'])
  })

  test('chủ sân', async ({ page }) => {
    await loginByApi(page, SEED_OWNER_EMAIL)
    const venue = runSql(`SELECT v.id FROM venues v JOIN users u ON u.id = v.owner_id WHERE u.email = '${SEED_OWNER_EMAIL}' ORDER BY v.created_at LIMIT 1`)
    await expectFits(page, ['/owner', '/owner/booking-requests', '/owner/bookings', '/owner/disputes', '/owner/finance', '/owner/payments',
      '/owner/profile', '/owner/reviews', '/owner/venues', '/owner/venues/new', `/owner/venues/${venue}`, '/notifications'])
  })

  test('quản trị viên', async ({ page }) => {
    await loginByApi(page, SEED_ADMIN_EMAIL)
    await expectFits(page, ['/admin', '/admin/commission-payments', '/admin/commission-transactions', '/admin/disputes', '/admin/fee-revenue',
      '/admin/fees', '/admin/matching', '/admin/owner', '/admin/permissions', '/admin/players', '/admin/review-reports', '/admin/settlements',
      '/admin/stats', '/admin/user-reports', '/admin/users', '/admin/venues', '/admin/vouchers'])
  })
})
