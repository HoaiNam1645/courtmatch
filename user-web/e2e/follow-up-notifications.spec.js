import { expect, test } from '@playwright/test'
import {
  createE2eUser, createE2eVenue, deleteE2eUsers, deleteE2eVenues, loginByApi, makeVenueBookable, nextMondayIso, runSql,
  SEED_ADMIN_EMAIL, SEED_OWNER_EMAIL, watchRuntimeErrors,
} from './helpers'

// S7: các thông báo trước đây còn thiếu, kiểm tra trên chuông thông báo và màn hình mở ra.
const API = 'http://127.0.0.1:8080'
const PLAYER = 'e2e-s7-player@example.com'
const ctx = {}

function cleanup() {
  runSql(`DELETE FROM notifications WHERE data_json ->> 'bookingId' IN (SELECT b.id::text FROM bookings b JOIN venues v ON v.id = b.venue_id WHERE v.name LIKE 'E2E %')
          OR data_json ->> 'venueId' IN (SELECT id::text FROM venues WHERE name LIKE 'E2E %')`)
  runSql(`DELETE FROM venue_reviews WHERE venue_id IN (SELECT id FROM venues WHERE name LIKE 'E2E %')`)
  deleteE2eVenues()
  deleteE2eUsers()
}

async function login(request, email) {
  return (await (await request.post(`${API}/api/v1/auth/login`, { data: { emailOrPhone: email, password: 'Courtly@123' } })).json()).accessToken
}

test.describe.serial('S7 thông báo bổ sung', () => {
  test.beforeAll(async ({ request }) => {
    cleanup()
    runSql(`UPDATE notifications SET read_at = now() WHERE read_at IS NULL AND user_id = (SELECT id FROM users WHERE email = '${SEED_OWNER_EMAIL}')`)
    createE2eUser({ tag: 's7-player', name: 'E2E Khach Theo Doi' })
    ctx.ownerToken = await login(request, SEED_OWNER_EMAIL)
    ctx.playerToken = await login(request, PLAYER)
    ctx.adminToken = await login(request, SEED_ADMIN_EMAIL)
    ctx.venue = await createE2eVenue({ request }, ctx.ownerToken, 'E2E Sân Theo Dõi')
  })
  test.afterAll(cleanup)

  test('chủ sân thêm sân: admin được báo; admin duyệt: chủ sân được báo và mở đúng sân', async ({ page }) => {
    const pending = runSql(`SELECT count(*) FROM notifications n JOIN users u ON u.id = n.user_id WHERE u.email = '${SEED_ADMIN_EMAIL}' AND n.type = 'venue_approval' AND n.data_json ->> 'venueId' = '${ctx.venue.id}'`)
    expect(pending).toBe('1')
    makeVenueBookable(ctx.venue.id)
    runSql(`UPDATE venues SET approval_status = 'pending', status = 'pending' WHERE id = '${ctx.venue.id}'`)
    const approved = await page.request.post(`${API}/api/v1/admin/venues/${ctx.venue.id}/approve`, { headers: { Authorization: `Bearer ${ctx.adminToken}` } })
    expect(approved.status(), await approved.text()).toBe(200)

    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, SEED_OWNER_EMAIL)
    await page.goto('/owner')
    await page.getByTestId('bell').click()
    const item = page.getByTestId('bell-list').getByRole('listitem').filter({ hasText: 'Sân đã được duyệt' }).first()
    await expect(item).toContainText('E2E Sân Theo Dõi')
    await item.getByRole('button').click()
    await expect(page).toHaveURL(`/owner/venues/${ctx.venue.id}`)
    assertNoErrors()
  })

  test('khách chơi xong đánh giá 2 sao: chủ sân được báo trên chuông và mở trang đánh giá', async ({ page, browser }) => {
    const created = await page.request.post(`${API}/api/v1/bookings`, {
      headers: { Authorization: `Bearer ${ctx.playerToken}` },
      data: { courtId: ctx.venue.courts[0].id, startTime: `${nextMondayIso()}T06:00:00+07:00`, durationMinutes: 60 },
    })
    const booking = await created.json()
    await page.request.post(`${API}/api/v1/owner/booking-requests/${booking.id}/accept`, { headers: { Authorization: `Bearer ${ctx.ownerToken}` } })
    const payment = await (await page.request.get(`${API}/api/v1/payments/by-booking/${booking.id}`, { headers: { Authorization: `Bearer ${ctx.playerToken}` } })).json()
    await page.request.post(`${API}/api/v1/payments/${payment.id}/pay-at-venue`, { headers: { Authorization: `Bearer ${ctx.playerToken}` } })
    runSql(`UPDATE booking_items SET start_time = now() - interval '3 hours', end_time = now() - interval '2 hours' WHERE booking_id = '${booking.id}'`)
    // Job tự hoàn thành tắt trong môi trường E2E nên đánh dấu hoàn thành bằng SQL; thông báo "Buổi chơi đã xong" do job gửi
    // đã có test backend (PlayerFollowUpNotificationTest), ở đây chỉ kiểm tra phía chủ sân khi có đánh giá mới.
    runSql(`UPDATE bookings SET status = 'completed', completed_at = now() WHERE id = '${booking.id}'`)

    const review = await page.request.post(`${API}/api/v1/bookings/${booking.id}/venue-review`, {
      headers: { Authorization: `Bearer ${ctx.playerToken}` }, data: { rating: 2, comment: 'Đèn sân hỏng một bóng' },
    })
    expect(review.status(), await review.text()).toBe(201)

    const owner = await browser.newContext()
    const ownerPage = await owner.newPage()
    const assertNoErrors = watchRuntimeErrors(ownerPage)
    await loginByApi(ownerPage, SEED_OWNER_EMAIL)
    await ownerPage.goto('/owner')
    await ownerPage.getByTestId('bell').click()
    const item = ownerPage.getByTestId('bell-list').getByRole('listitem').filter({ hasText: 'Sân của bạn có đánh giá mới' }).first()
    await expect(item).toContainText('2 sao')
    await expect(item).toContainText('Đèn sân hỏng một bóng')
    await item.getByRole('button').click()
    await expect(ownerPage).toHaveURL('/owner/reviews')
    assertNoErrors()
    await owner.close()
  })

  test('admin khóa người chơi đang có booking: chủ sân được báo; người chơi đăng nhập thấy lý do', async ({ page }) => {
    const created = await page.request.post(`${API}/api/v1/bookings`, {
      headers: { Authorization: `Bearer ${ctx.playerToken}` },
      data: { courtId: ctx.venue.courts[0].id, startTime: `${nextMondayIso()}T08:00:00+07:00`, durationMinutes: 60 },
    })
    const booking = await created.json()
    const playerId = runSql(`SELECT id FROM users WHERE email = '${PLAYER}'`)
    const banned = await page.request.post(`${API}/api/v1/admin/users/${playerId}/status`, {
      headers: { Authorization: `Bearer ${ctx.adminToken}` }, data: { status: 'banned', reason: 'Gian lận kết quả trận' },
    })
    expect(banned.status(), await banned.text()).toBe(200)
    expect(runSql(`SELECT content FROM notifications n JOIN users u ON u.id = n.user_id WHERE u.email = '${SEED_OWNER_EMAIL}' AND n.type = 'player_restricted' ORDER BY n.created_at DESC LIMIT 1`))
      .toContain(booking.bookingCode)

    await page.goto('/login')
    await page.locator('[name="courtly_login_email"]').fill(PLAYER)
    await page.locator('[name="courtly_login_password"]').fill('Courtly@123')
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click()
    await expect(page.getByRole('alert')).toContainText('Tài khoản đang bị khóa. Lý do: Gian lận kết quả trận')
  })
})
