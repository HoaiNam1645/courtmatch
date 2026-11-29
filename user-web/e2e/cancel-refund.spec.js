import { expect, test } from '@playwright/test'
import {
  createE2eUser, createE2eVenue, deleteE2eUsers, deleteE2eVenues, loginByApi, makeVenueBookable, nextMondayIso, runSql,
  SEED_OWNER_EMAIL, watchRuntimeErrors,
} from './helpers'

// S4: người chơi hủy booking đã trả tiền -> biết trước được hoàn bao nhiêu -> chủ sân hoàn và báo lại -> người chơi xác nhận.
const API = 'http://127.0.0.1:8080'
const PLAYER = 'e2e-s4-player@example.com'
const MOBILE = { width: 390, height: 844 }
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==', 'base64')
const ctx = {}

function cleanup() {
  runSql(`DELETE FROM notifications WHERE data_json ->> 'bookingId' IN (SELECT b.id::text FROM bookings b JOIN venues v ON v.id = b.venue_id WHERE v.name LIKE 'E2E %')`)
  deleteE2eVenues()
  deleteE2eUsers()
}

/** Booking đã được chủ sân xác nhận thu tiền, ngày thứ Hai tới. */
async function paidBooking(page, time) {
  const auth = (token) => ({ Authorization: `Bearer ${token}` })
  const created = await page.request.post(`${API}/api/v1/bookings`, {
    headers: auth(ctx.playerToken),
    data: { courtId: ctx.venue.courts[0].id, startTime: `${nextMondayIso()}T${time}:00+07:00`, durationMinutes: 60 },
  })
  expect(created.status(), await created.text()).toBe(201)
  const booking = await created.json()
  expect((await page.request.post(`${API}/api/v1/owner/booking-requests/${booking.id}/accept`, { headers: auth(ctx.ownerToken) })).status()).toBe(200)
  const payment = await (await page.request.get(`${API}/api/v1/payments/by-booking/${booking.id}`, { headers: auth(ctx.playerToken) })).json()
  expect((await page.request.post(`${API}/api/v1/payments/${payment.id}/report-paid`, { headers: auth(ctx.playerToken), data: { method: 'owner_bank_transfer' } })).status()).toBe(200)
  expect((await page.request.post(`${API}/api/v1/owner/payments/${payment.id}/confirm`, { headers: auth(ctx.ownerToken) })).status()).toBe(200)
  return booking
}

/** Dời giờ chơi của booking về sau {@code minutes} phút nữa. */
function moveStart(bookingId, minutes) {
  runSql(`UPDATE booking_items SET start_time = now() + interval '${minutes} minutes', end_time = now() + interval '${minutes + 60} minutes' WHERE booking_id = '${bookingId}'`)
}

test.describe.serial('S4 hủy booking đã trả tiền và hoàn tiền', () => {
  test.beforeAll(async ({ request }) => {
    cleanup()
    createE2eUser({ tag: 's4-player', name: 'E2E Khach Huy San' })
    const login = async (email) => (await (await request.post(`${API}/api/v1/auth/login`, { data: { emailOrPhone: email, password: 'Courtly@123' } })).json()).accessToken
    ctx.ownerToken = await login(SEED_OWNER_EMAIL)
    ctx.playerToken = await login(PLAYER)
    ctx.venue = await createE2eVenue({ request }, ctx.ownerToken, 'E2E Sân Hủy Hoàn Tiền')
    makeVenueBookable(ctx.venue.id)
  })
  test.afterAll(cleanup)

  test('người chơi (điện thoại) thấy chính sách cụ thể, hộp xác nhận báo được hoàn 100%, hủy xong thấy khoản chờ chủ sân hoàn', async ({ page }) => {
    await page.setViewportSize(MOBILE)
    const booking = await paidBooking(page, '06:00')
    moveStart(booking.id, 3 * 24 * 60)
    ctx.booking = booking
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, PLAYER)
    await page.goto(`/bookings/${booking.id}`)
    await expect(page.getByTestId('cancel-policy')).toContainText('Hoàn 100% nếu hủy trước')
    await page.getByRole('button', { name: 'Hủy đặt sân' }).click()
    await expect(page.getByTestId('cancel-refund-summary')).toContainText('120.000đ (100% số đã trả)')
    await page.getByRole('button', { name: 'Xác nhận hủy' }).click()
    await expect(page.getByText('Booking đã hủy')).toBeVisible()
    await expect(page.getByText('Chờ chủ sân hoàn tiền')).toBeVisible()
    expect(runSql(`SELECT status || '|' || amount::int FROM refunds WHERE booking_id = '${booking.id}'`)).toBe('awaiting_owner_refund|120000')
    expect(await page.evaluate(() => document.body.scrollWidth)).toBeLessThanOrEqual(MOBILE.width)
    assertNoErrors()
  })

  test('chủ sân mở thông báo, thấy số phải hoàn trong chi tiết booking và báo đã hoàn kèm ảnh', async ({ page }) => {
    const { booking } = ctx
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, SEED_OWNER_EMAIL)
    await page.goto('/owner')
    await page.getByTestId('bell').click()
    const notice = page.getByTestId('bell-list').getByRole('listitem').filter({ hasText: booking.bookingCode }).filter({ hasText: 'cần hoàn tiền' }).first()
    await expect(notice).toContainText('Bạn cần hoàn 120.000đ')
    await notice.getByRole('button').click()
    await expect(page).toHaveURL(`/owner/bookings?booking=${booking.id}`)
    const drawer = page.getByTestId('booking-drawer')
    await expect(drawer).toContainText('Khoản bạn cần hoàn cho người chơi')
    await drawer.getByRole('button', { name: /Báo đã hoàn tiền/ }).click()
    await page.getByTestId('refund-dialog').locator('input[type="file"]').setInputFiles({ name: 'ck.png', mimeType: 'image/png', buffer: PNG })
    await page.getByTestId('refund-dialog').getByRole('button', { name: 'Gửi báo cáo hoàn tiền' }).click()
    await expect.poll(() => runSql(`SELECT status FROM refunds WHERE booking_id = '${booking.id}'`)).toBe('owner_reported_refunded')
    assertNoErrors()
  })

  test('người chơi được báo, xác nhận đã nhận tiền thì khoản hoàn hoàn tất và thanh toán thành đã hoàn', async ({ page }) => {
    const { booking } = ctx
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, PLAYER)
    await page.goto('/')
    await page.getByTestId('bell').click()
    const notice = page.getByTestId('bell-list').getByRole('listitem').filter({ hasText: 'Chủ sân báo đã hoàn tiền cho bạn' }).first()
    await notice.getByRole('button').click()
    await expect(page).toHaveURL(`/bookings/${booking.id}`)
    await page.getByRole('button', { name: 'Đã nhận tiền' }).first().click()
    await page.getByTestId('refund-dialog').getByRole('button', { name: 'Đã nhận tiền' }).click()
    await expect(page.getByText('Đã hoàn tất')).toBeVisible()
    expect(runSql(`SELECT p.status FROM payments p WHERE p.booking_id = '${booking.id}'`)).toBe('refunded')
    assertNoErrors()
  })

  test('còn dưới 2 giờ: không có nút hủy, màn hình nói rõ lý do', async ({ page }) => {
    const booking = await paidBooking(page, '07:00')
    moveStart(booking.id, 90)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, PLAYER)
    await page.goto(`/bookings/${booking.id}`)
    await expect(page.getByTestId('cancel-blocked')).toContainText('ít nhất 2 giờ')
    await expect(page.getByRole('button', { name: 'Hủy đặt sân' })).toHaveCount(0)
    assertNoErrors()
  })

  test('còn 5 giờ: hộp xác nhận báo hoàn 50%', async ({ page }) => {
    const booking = await paidBooking(page, '08:00')
    moveStart(booking.id, 5 * 60)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, PLAYER)
    await page.goto(`/bookings/${booking.id}`)
    await page.getByRole('button', { name: 'Hủy đặt sân' }).click()
    await expect(page.getByTestId('cancel-refund-summary')).toContainText('60.000đ (50% số đã trả)')
    assertNoErrors()
  })
})
