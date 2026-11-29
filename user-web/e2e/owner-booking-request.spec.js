import { expect, test } from '@playwright/test'
import {
  createE2eUser, createE2eVenue, createTemporaryOwner, deleteE2eUsers, deleteE2eVenues, deleteTemporaryOwner, loginByApi,
  makeVenueBookable, nextMondayIso, runSql, SEED_OWNER_EMAIL, watchRuntimeErrors,
} from './helpers'

// S1: chủ sân biết ngay khi có yêu cầu đặt sân mới; trang Tổng quan hiện việc cần xử lý và dẫn tới đúng màn.
const API = 'http://127.0.0.1:8080'
const PLAYER = 'e2e-s1-player@example.com'
const TEMP_OWNER = 'e2e-s1-owner@example.com'
const MOBILE = { width: 390, height: 844 }
const ctx = {}

async function token(page, email) {
  const response = await page.request.post(`${API}/api/v1/auth/login`, { data: { emailOrPhone: email, password: 'Courtly@123' } })
  expect(response.status(), await response.text()).toBe(200)
  return (await response.json()).accessToken
}

async function book(page, time) {
  const response = await page.request.post(`${API}/api/v1/bookings`, {
    headers: { Authorization: `Bearer ${ctx.playerToken}` },
    data: { courtId: ctx.venue.courts[0].id, startTime: `${nextMondayIso()}T${time}:00+07:00`, durationMinutes: 60 },
  })
  expect(response.status(), await response.text()).toBe(201)
  return response.json()
}

async function overview(page) {
  const response = await page.request.get(`${API}/api/v1/owner/overview`, { headers: { Authorization: `Bearer ${ctx.ownerToken}` } })
  expect(response.status()).toBe(200)
  return response.json()
}

function cleanup() {
  runSql(`DELETE FROM notifications WHERE data_json ->> 'bookingId' IN (SELECT b.id::text FROM bookings b JOIN venues v ON v.id = b.venue_id WHERE v.name LIKE 'E2E %')`)
  deleteE2eVenues()
  deleteE2eUsers()
  deleteTemporaryOwner(TEMP_OWNER)
}

test.describe.serial('S1 chủ sân nhận yêu cầu đặt sân mới', () => {
  test.beforeAll(async ({ request }) => {
    cleanup()
    createE2eUser({ tag: 's1-player', name: 'E2E Khach Dat San' })
    const login = async (email) => (await (await request.post(`${API}/api/v1/auth/login`, { data: { emailOrPhone: email, password: 'Courtly@123' } })).json()).accessToken
    ctx.ownerToken = await login(SEED_OWNER_EMAIL)
    ctx.playerToken = await login(PLAYER)
    ctx.venue = await createE2eVenue({ request }, ctx.ownerToken, 'E2E Sân Yêu Cầu Mới')
    makeVenueBookable(ctx.venue.id)
  })
  test.afterAll(cleanup)

  for (const viewport of [null, MOBILE]) {
    test(`khách gửi yêu cầu: chủ sân thấy ở chuông, bấm vào mở trang yêu cầu đúng booking (${viewport ? 'điện thoại' : 'máy tính'})`, async ({ page }) => {
      if (viewport) await page.setViewportSize(viewport)
      const booking = await book(page, viewport ? '07:00' : '06:00')
      const assertNoErrors = watchRuntimeErrors(page)
      await loginByApi(page, SEED_OWNER_EMAIL)
      await page.goto('/owner')
      await page.getByTestId('bell').click()
      const item = page.getByTestId('bell-list').getByRole('listitem').filter({ hasText: booking.bookingCode }).first()
      await expect(item).toContainText('Yêu cầu đặt sân mới')
      await expect(item).toContainText('E2E Khach Dat San')
      await expect(item).toContainText('Hạn duyệt')
      await item.getByRole('button').click()
      await expect(page).toHaveURL(/\/owner\/booking-requests$/)
      await expect(page.getByText(booking.bookingCode)).toBeVisible()
      if (viewport) expect(await page.evaluate(() => document.body.scrollWidth)).toBeLessThanOrEqual(viewport.width)
      assertNoErrors()
    })
  }

  test('S2: người chơi thấy hạn chủ sân phản hồi ở chi tiết booking, khớp hạn đã lưu và nằm trong giờ mở cửa', async ({ page }) => {
    const booking = await book(page, '09:00')
    const saved = runSql(`SELECT to_char(owner_response_expires_at AT TIME ZONE 'Asia/Ho_Chi_Minh', 'HH24:MI DD/MM') FROM bookings WHERE id = '${booking.id}'`)
    const [clock] = saved.split(' ')
    expect(clock >= '05:00' && clock <= '23:00').toBeTruthy()
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, PLAYER)
    await page.goto(`/bookings/${booking.id}`)
    const deadline = page.getByTestId('owner-deadline')
    await expect(deadline).toContainText('Hạn chủ sân phản hồi')
    await expect(deadline).toContainText(`${clock}, ${saved.split(' ')[1]}`)
    assertNoErrors()
  })

  test('Tổng quan: ô "yêu cầu chờ duyệt" khớp số thật và dẫn tới trang yêu cầu', async ({ page }) => {
    const assertNoErrors = watchRuntimeErrors(page)
    const counts = await overview(page)
    expect(counts.pendingRequests).toBeGreaterThanOrEqual(2)
    await loginByApi(page, SEED_OWNER_EMAIL)
    await page.goto('/owner')
    await expect(page.getByTestId('owner-todo-requests-count')).toHaveText(String(counts.pendingRequests))
    await page.getByTestId('owner-todo-requests').click()
    await expect(page).toHaveURL(/\/owner\/booking-requests$/)
    assertNoErrors()
  })

  test('Tổng quan: khách báo đã trả thì có ô "thanh toán chờ xác nhận", bấm vào mở danh sách đã lọc', async ({ page }) => {
    const assertNoErrors = watchRuntimeErrors(page)
    const booking = await book(page, '08:00')
    const accepted = await page.request.post(`${API}/api/v1/owner/booking-requests/${booking.id}/accept`, { headers: { Authorization: `Bearer ${ctx.ownerToken}` } })
    expect(accepted.status()).toBe(200)
    const payment = await (await page.request.get(`${API}/api/v1/payments/by-booking/${booking.id}`, { headers: { Authorization: `Bearer ${ctx.playerToken}` } })).json()
    const reported = await page.request.post(`${API}/api/v1/payments/${payment.id}/report-paid`, { headers: { Authorization: `Bearer ${ctx.playerToken}` }, data: { method: 'owner_bank_transfer' } })
    expect(reported.status(), await reported.text()).toBe(200)

    const counts = await overview(page)
    await loginByApi(page, SEED_OWNER_EMAIL)
    await page.goto('/owner')
    await expect(page.getByTestId('owner-todo-payments-count')).toHaveText(String(counts.paymentsToConfirm))
    await page.getByTestId('owner-todo-payments').click()
    await expect(page).toHaveURL(/\/owner\/payments\?status=payer_reported$/)
    await expect(page.getByText(booking.bookingCode)).toBeVisible()
    assertNoErrors()
  })

  test('chủ sân chưa có việc gì: Tổng quan nói rõ không có việc chờ', async ({ page }) => {
    createTemporaryOwner(TEMP_OWNER)
    runSql(`UPDATE users SET password_change_required = false WHERE email = '${TEMP_OWNER}'`)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, TEMP_OWNER)
    await page.goto('/owner')
    await expect(page.getByTestId('owner-todo-empty')).toBeVisible()
    assertNoErrors()
  })

  test('chủ sân còn phải đổi mật khẩu: vào /owner được chuyển sang đổi mật khẩu, không gọi API nào bị 403', async ({ page }) => {
    createTemporaryOwner(TEMP_OWNER)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, TEMP_OWNER)
    await page.goto('/owner')
    await expect(page).toHaveURL(/\/owner\/change-password$/)
    await page.waitForLoadState('networkidle')
    assertNoErrors()
  })
})
