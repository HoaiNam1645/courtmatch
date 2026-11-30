import { expect, test } from '@playwright/test'
import {
  createE2eUser, createE2eVenue, deleteE2eUsers, deleteE2eVenues, loginByApi, makeVenueBookable, nextMondayIso, runSql,
  SEED_OWNER_EMAIL, watchRuntimeErrors,
} from './helpers'

// S5: A đặt sân gắn B -> B được báo, xem và trả lời -> A và chủ sân thấy trả lời; B không thấy thanh toán của A.
const API = 'http://127.0.0.1:8080'
const A = 'e2e-s5-a@example.com'
const B = 'e2e-s5-b@example.com'
const MOBILE = { width: 390, height: 844 }
const ctx = {}

function cleanup() {
  runSql(`DELETE FROM notifications WHERE data_json ->> 'bookingId' IN (SELECT b.id::text FROM bookings b JOIN venues v ON v.id = b.venue_id WHERE v.name LIKE 'E2E %')`)
  deleteE2eVenues()
  deleteE2eUsers()
}

async function bookWithB(page, time) {
  const created = await page.request.post(`${API}/api/v1/bookings`, {
    headers: { Authorization: `Bearer ${ctx.aToken}` },
    data: { courtId: ctx.venue.courts[0].id, startTime: `${nextMondayIso()}T${time}:00+07:00`, durationMinutes: 60, partnerUserId: ctx.bId },
  })
  expect(created.status(), await created.text()).toBe(201)
  return created.json()
}

test.describe.serial('S5 đối tác B được mời chơi cùng', () => {
  test.beforeAll(async ({ request }) => {
    cleanup()
    createE2eUser({ tag: 's5-a', name: 'E2E Nguoi Dat A' })
    createE2eUser({ tag: 's5-b', name: 'E2E Doi Tac B' })
    ctx.bId = runSql(`SELECT id FROM users WHERE email = '${B}'`)
    const login = async (email) => (await (await request.post(`${API}/api/v1/auth/login`, { data: { emailOrPhone: email, password: 'Courtly@123' } })).json()).accessToken
    ctx.ownerToken = await login(SEED_OWNER_EMAIL)
    ctx.aToken = await login(A)
    ctx.venue = await createE2eVenue({ request }, ctx.ownerToken, 'E2E Sân Mời Chơi Cùng')
    makeVenueBookable(ctx.venue.id)
  })
  test.afterAll(cleanup)

  test('B (điện thoại) được báo, mở lời mời, bấm Tham gia; Lịch đặt của B có booking với nhãn được mời', async ({ page }) => {
    await page.setViewportSize(MOBILE)
    const booking = await bookWithB(page, '06:00')
    ctx.joined = booking
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, B)
    await page.goto('/')
    await page.getByTestId('bell').click()
    const notice = page.getByTestId('bell-list').getByRole('listitem').filter({ hasText: 'Bạn được mời chơi cùng' }).first()
    await expect(notice).toContainText('E2E Nguoi Dat A')
    await notice.getByRole('button').click()
    await expect(page).toHaveURL(`/bookings/${booking.id}`)
    await expect(page.getByTestId('detail-partner')).toContainText('E2E Nguoi Dat A mời bạn chơi cùng')
    await expect(page.getByRole('button', { name: 'Hủy đặt sân' })).toHaveCount(0)
    await page.getByTestId('partner-join').click()
    await expect(page.getByTestId('partner-status')).toHaveText('Sẽ chơi cùng')

    await page.goto('/bookings')
    await page.getByRole('button', { name: 'Chờ xử lý' }).click()
    await expect(page.getByTestId('booking-invited-by').first()).toContainText('Được E2E Nguoi Dat A mời chơi cùng')
    expect(await page.evaluate(() => document.body.scrollWidth)).toBeLessThanOrEqual(MOBILE.width)
    assertNoErrors()
  })

  test('A được báo B tham gia, thấy trạng thái ở chi tiết; chủ sân thấy đối tác trên yêu cầu', async ({ page, browser }) => {
    const booking = ctx.joined
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, A)
    await page.goto('/')
    await page.getByTestId('bell').click()
    await expect(page.getByTestId('bell-list').getByRole('listitem').filter({ hasText: 'Đối tác sẽ chơi cùng bạn' }).first()).toContainText('E2E Doi Tac B')
    await page.goto(`/bookings/${booking.id}`)
    await expect(page.getByTestId('partner-status')).toHaveText('Sẽ chơi cùng')
    assertNoErrors()

    const owner = await browser.newContext()
    const ownerPage = await owner.newPage()
    await loginByApi(ownerPage, SEED_OWNER_EMAIL)
    await ownerPage.goto('/owner/booking-requests')
    await expect(ownerPage.getByText(booking.bookingCode)).toBeVisible()
    await expect(ownerPage.getByTestId('request-partner').filter({ hasText: 'E2E Doi Tac B' })).toContainText('Chơi cùng E2E Doi Tac B (Sẽ chơi cùng)')
    await owner.close()
  })

  test('chủ sân duyệt: B được báo nhưng không thấy hướng dẫn thanh toán của A', async ({ page }) => {
    const booking = ctx.joined
    expect((await page.request.post(`${API}/api/v1/owner/booking-requests/${booking.id}/accept`, { headers: { Authorization: `Bearer ${ctx.ownerToken}` } })).status()).toBe(200)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, B)
    await page.goto(`/bookings/${booking.id}`)
    await expect(page.getByTestId('detail-partner')).toBeVisible()
    await expect(page.getByTestId('detail-awaiting-payment')).toHaveCount(0)
    expect(runSql(`SELECT count(*) FROM notifications n JOIN users u ON u.id = n.user_id WHERE u.email = '${B}' AND n.title = 'Chủ sân đã nhận booking bạn được mời'`)).toBe('1')
    assertNoErrors()
  })

  test('B không tham gia kèm lý do: về Lịch đặt, booking biến mất với B; A thấy lý do', async ({ page, browser }) => {
    const booking = await bookWithB(page, '07:00')
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, B)
    await page.goto(`/bookings/${booking.id}`)
    await page.getByTestId('partner-decline-open').click()
    await page.getByTestId('partner-decline-reason').fill('Trùng lịch học')
    await page.getByTestId('partner-decline').click()
    await expect(page).toHaveURL('/bookings')
    await expect(page.getByText(booking.bookingCode)).toHaveCount(0)
    assertNoErrors()

    const a = await browser.newContext()
    const aPage = await a.newPage()
    await loginByApi(aPage, A)
    await aPage.goto(`/bookings/${booking.id}`)
    await expect(aPage.getByTestId(`partner-row-${ctx.bId}`)).toContainText('E2E Doi Tac B')
    await expect(aPage.getByTestId(`partner-row-${ctx.bId}`)).toContainText('Không tham gia: Trùng lịch học')
    await a.close()
  })
})
