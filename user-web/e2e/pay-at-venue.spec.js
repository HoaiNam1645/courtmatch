import { expect, test } from '@playwright/test'
import {
  createE2eUser, createE2eVenue, deleteE2eUsers, deleteE2eVenues, loginByApi, makeVenueBookable, nextMondayIso, runSql,
  SEED_OWNER_EMAIL, watchRuntimeErrors,
} from './helpers'

// S3: người chơi chọn trả tiền mặt tại sân -> giữ chỗ tới giờ chơi; chủ sân xác nhận đã thu khi khách tới.
const API = 'http://127.0.0.1:8080'
const PLAYER = 'e2e-s3-player@example.com'
const MOBILE = { width: 390, height: 844 }
const ctx = {}

function cleanup() {
  runSql(`DELETE FROM notifications WHERE data_json ->> 'bookingId' IN (SELECT b.id::text FROM bookings b JOIN venues v ON v.id = b.venue_id WHERE v.name LIKE 'E2E %')`)
  deleteE2eVenues()
  deleteE2eUsers()
}

async function acceptedBooking(page, time) {
  const created = await page.request.post(`${API}/api/v1/bookings`, {
    headers: { Authorization: `Bearer ${ctx.playerToken}` },
    data: { courtId: ctx.venue.courts[0].id, startTime: `${nextMondayIso()}T${time}:00+07:00`, durationMinutes: 60 },
  })
  expect(created.status(), await created.text()).toBe(201)
  const booking = await created.json()
  const accepted = await page.request.post(`${API}/api/v1/owner/booking-requests/${booking.id}/accept`, { headers: { Authorization: `Bearer ${ctx.ownerToken}` } })
  expect(accepted.status()).toBe(200)
  const payment = await (await page.request.get(`${API}/api/v1/payments/by-booking/${booking.id}`, { headers: { Authorization: `Bearer ${ctx.playerToken}` } })).json()
  return { booking, payment }
}

test.describe.serial('S3 trả tiền mặt tại sân', () => {
  test.beforeAll(async ({ request }) => {
    cleanup()
    createE2eUser({ tag: 's3-player', name: 'E2E Khach Tien Mat' })
    const login = async (email) => (await (await request.post(`${API}/api/v1/auth/login`, { data: { emailOrPhone: email, password: 'Courtly@123' } })).json()).accessToken
    ctx.ownerToken = await login(SEED_OWNER_EMAIL)
    ctx.playerToken = await login(PLAYER)
    ctx.venue = await createE2eVenue({ request }, ctx.ownerToken, 'E2E Sân Tiền Mặt')
    makeVenueBookable(ctx.venue.id)
  })
  test.afterAll(cleanup)

  test('người chơi (điện thoại) chọn tiền mặt: giữ chỗ, hết đồng hồ 30 phút, chi tiết booking ghi rõ', async ({ page }) => {
    await page.setViewportSize(MOBILE)
    const { booking, payment } = await acceptedBooking(page, '06:00')
    ctx.first = { booking, payment }
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, PLAYER)
    await page.goto(`/payments/${payment.id}`)
    await expect(page.getByTestId('payment-countdown')).toBeVisible()
    await page.getByRole('button', { name: /Tiền mặt/ }).click()
    await expect(page.getByText('Chỗ sẽ được giữ tới giờ chơi')).toBeVisible()
    await page.getByTestId('pay-at-venue').click()
    await expect(page.getByTestId('cash-held')).toContainText('Bạn đã chọn trả tiền mặt tại sân')
    await expect(page.getByTestId('payment-countdown')).toHaveCount(0)
    expect(runSql(`SELECT method || '|' || coalesce(expired_at::text, 'null') FROM payments WHERE id = '${payment.id}'`)).toBe('cash|null')

    // Mở lại trang: vẫn hiện đúng trạng thái đã giữ chỗ bằng tiền mặt.
    await page.reload()
    await expect(page.getByTestId('cash-held')).toBeVisible()
    await page.goto(`/bookings/${booking.id}`)
    await expect(page.getByTestId('detail-awaiting-payment')).toContainText('Đã giữ chỗ, trả tiền mặt tại sân')
    expect(await page.evaluate(() => document.body.scrollWidth)).toBeLessThanOrEqual(MOBILE.width)
    assertNoErrors()
  })

  test('chủ sân thấy thông báo và danh sách ghi khách trả tiền mặt, xác nhận đã thu thì booking được xác nhận', async ({ page, browser }) => {
    const { booking, payment } = ctx.first
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, SEED_OWNER_EMAIL)
    await page.goto('/owner')
    await page.getByTestId('bell').click()
    const notice = page.getByTestId('bell-list').getByRole('listitem').filter({ hasText: booking.bookingCode }).filter({ hasText: 'tiền mặt' }).first()
    await expect(notice).toContainText('Khách sẽ trả tiền mặt tại sân')
    await notice.getByRole('button').click()
    await expect(page).toHaveURL(/\/owner\/payments\?status=awaiting_payment$/)

    const row = page.getByRole('listitem').filter({ hasText: booking.bookingCode })
    await expect(row.getByTestId('payment-cash-held')).toBeVisible()
    await row.getByRole('button', { name: `Xem chi tiết thanh toán ${booking.bookingCode}` }).click()
    await expect(page.getByTestId('payment-drawer-cash-held')).toBeVisible()
    await page.getByTestId('payment-confirm').click()
    await expect.poll(() => runSql(`SELECT status FROM payments WHERE id = '${payment.id}'`)).toBe('confirmed')
    expect(runSql(`SELECT status FROM bookings WHERE id = '${booking.id}'`)).toBe('confirmed')
    assertNoErrors()

    const player = await browser.newContext()
    const playerPage = await player.newPage()
    await loginByApi(playerPage, PLAYER)
    await playerPage.goto('/')
    await playerPage.getByTestId('bell').click()
    await expect(playerPage.getByTestId('bell-list').getByRole('listitem').filter({ hasText: booking.bookingCode }).first()).toContainText('Chủ sân đã xác nhận thu tiền')
    await player.close()
  })

  test('đã chọn tiền mặt nhưng đổi ý chuyển khoản: vẫn báo đã chuyển được', async ({ page }) => {
    const { payment } = await acceptedBooking(page, '07:00')
    const held = await page.request.post(`${API}/api/v1/payments/${payment.id}/pay-at-venue`, { headers: { Authorization: `Bearer ${ctx.playerToken}` } })
    expect(held.status()).toBe(200)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, PLAYER)
    await page.goto(`/payments/${payment.id}`)
    await page.getByRole('button', { name: /Chuyển khoản/ }).first().click()
    await page.getByRole('button', { name: 'Tôi đã chuyển khoản' }).click()
    await expect.poll(() => runSql(`SELECT status || '|' || method FROM payments WHERE id = '${payment.id}'`)).toBe('payer_reported|owner_bank_transfer')
    assertNoErrors()
  })
})
