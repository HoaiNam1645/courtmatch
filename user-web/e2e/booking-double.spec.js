import { expect, test } from '@playwright/test'
import {
  createE2eUser, createE2eVenue, deleteE2eUsers, deleteE2eVenues, loginByApi, makeVenueBookable, nextMondayIso, runSql,
  SEED_OWNER_EMAIL, watchRuntimeErrors,
} from './helpers'

// Đánh đôi từ booking: A mời tối đa 3 người chơi cùng, mỗi người trả lời riêng, tiền chia theo số người;
// ghi trận đôi điền sẵn đủ 4 người, A chỉ chọn đồng đội.
const API = 'http://127.0.0.1:8080'
const MOBILE = { width: 390, height: 844 }
const email = (tag) => `e2e-dbl-${tag}@example.com`
const ctx = {}

function cleanup() {
  runSql(`DELETE FROM matches WHERE created_by IN (SELECT id FROM users WHERE email LIKE 'e2e-dbl-%')`)
  deleteE2eVenues()
  deleteE2eUsers()
}

async function login(request, address) {
  return (await (await request.post(`${API}/api/v1/auth/login`, { data: { emailOrPhone: address, password: 'Courtly@123' } })).json()).accessToken
}

test.describe.serial('Đánh đôi: mời 3 người chơi cùng', () => {
  test.beforeAll(async ({ request }) => {
    cleanup()
    for (const [tag, name] of [['a', 'E2E Doi A'], ['b', 'E2E Doi B'], ['c', 'E2E Doi C'], ['d', 'E2E Doi D']]) {
      createE2eUser({ tag: `dbl-${tag}`, name })
      ctx[`${tag}Id`] = runSql(`SELECT id FROM users WHERE email = '${email(tag)}'`)
      ctx[`${tag}Token`] = await login(request, email(tag))
    }
    for (const tag of ['b', 'c', 'd']) {
      runSql(`INSERT INTO player_connections (user_id, partner_id, status) VALUES ('${ctx.aId}', '${ctx[`${tag}Id`]}', 'active'), ('${ctx[`${tag}Id`]}', '${ctx.aId}', 'active')`)
    }
    ctx.ownerToken = await login(request, SEED_OWNER_EMAIL)
    ctx.venue = await createE2eVenue({ request }, ctx.ownerToken, 'E2E Sân Đánh Đôi')
    makeVenueBookable(ctx.venue.id)
  })
  test.afterAll(cleanup)

  test('A chọn lần lượt B, C, D từ danh sách đối tác (đủ 3 thì không thêm được nữa), đặt sân: booking có 3 người chơi cùng', async ({ page }) => {
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, email('a'))
    await page.goto('/partners/connections')
    await page.getByTestId(`book-with-${ctx.bId}`).click()
    await expect(page).toHaveURL(/\/#venues$/)
    await page.goto('/partners/connections')
    await expect(page.getByTestId(`book-with-${ctx.bId}`)).toHaveText('Đã chọn chơi cùng')
    await expect(page.getByTestId(`book-with-${ctx.bId}`)).toBeDisabled()
    await page.getByTestId(`book-with-${ctx.cId}`).click()
    await expect(page.getByTestId('pending-partner-added')).toContainText('E2E Doi B, E2E Doi C (2/3 người)')
    await page.getByTestId(`book-with-${ctx.dId}`).click()
    await expect(page.getByTestId('pending-partner-added')).toContainText('(3/3 người, đủ đánh đôi)')

    const startAt = new Date(`${nextMondayIso()}T09:00:00+07:00`).toISOString()
    const quote = await (await page.request.post(`${API}/api/v1/bookings/quote`, { data: { courtId: ctx.venue.courts[0].id, startTime: startAt, durationMinutes: 60 } })).json()
    await page.evaluate((pending) => window.sessionStorage.setItem('courtly_pending_booking', JSON.stringify(pending)), {
      venueId: ctx.venue.id, venueName: ctx.venue.name, courtId: ctx.venue.courts[0].id, courtName: ctx.venue.courts[0].name,
      date: nextMondayIso(), startTime: '09:00', endTime: '10:00', startAt, endAt: new Date(Date.parse(startAt) + 3600000).toISOString(), durationMinutes: 60, price: Number(quote.totalAmount),
    })
    await page.goto('/booking/checkout')
    await expect(page.getByTestId('pending-partner-name')).toHaveCount(3)
    await expect(page.getByTestId('pending-partner-add')).toHaveCount(0)
    await page.locator('input[type="checkbox"][required]').check()
    await page.getByRole('button', { name: /Gửi yêu cầu|Đặt sân|Xác nhận/ }).last().click()
    await page.waitForURL(/\/bookings\/[0-9a-f-]{36}$/)
    ctx.bookingId = page.url().split('/').pop()
    ctx.payable = Number(quote.totalAmount)
    expect(runSql(`SELECT string_agg(u.full_name || ':' || bp.status, ',' ORDER BY bp.position) FROM booking_partners bp JOIN users u ON u.id = bp.user_id WHERE bp.booking_id = '${ctx.bookingId}'`))
      .toBe('E2E Doi B:invited,E2E Doi C:invited,E2E Doi D:invited')
    await expect(page.getByTestId('partner-list').getByRole('listitem')).toHaveCount(3)
    await expect(page.getByTestId('partner-share-amount')).toHaveText(`${Math.ceil(ctx.payable / 4).toLocaleString('vi-VN')}đ`)
    assertNoErrors()
  })

  test('C (điện thoại) thấy ai chơi cùng và phần 1/4; C không tham gia kèm lý do: A thấy lý do, tiền chia lại cho 3 người', async ({ page, browser }) => {
    await page.setViewportSize(MOBILE)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, email('c'))
    await page.goto(`/bookings/${ctx.bookingId}`)
    await expect(page.getByTestId('partner-others')).toContainText('E2E Doi B, E2E Doi D')
    await expect(page.getByTestId('partner-share')).toContainText('Chia đều 4 người')
    expect(await page.evaluate(() => document.body.scrollWidth)).toBeLessThanOrEqual(MOBILE.width)
    await page.getByTestId('partner-decline-open').click()
    await page.getByTestId('partner-decline-reason').fill('Trùng lịch làm')
    await page.getByTestId('partner-decline').click()
    await expect(page).toHaveURL('/bookings')
    assertNoErrors()

    const a = await browser.newContext()
    const aPage = await a.newPage()
    await loginByApi(aPage, email('a'))
    await aPage.goto(`/bookings/${ctx.bookingId}`)
    await expect(aPage.getByTestId(`partner-row-${ctx.cId}`)).toContainText('Không tham gia: Trùng lịch làm')
    await expect(aPage.getByTestId('partner-share')).toContainText('Chia đều 3 người')
    await aPage.goto('/bookings')
    await aPage.getByRole('button', { name: 'Chờ xử lý' }).click()
    await expect(aPage.getByTestId('booking-partner').first()).toContainText('E2E Doi B (Chờ trả lời), E2E Doi D (Chờ trả lời)')
    await a.close()
  })

  test('Ghi trận đôi từ booking có 3 người đã tham gia: điền sẵn 4 người, A chọn đồng đội, hai người còn lại là đối thủ', async ({ page, browser }) => {
    const created = await page.request.post(`${API}/api/v1/bookings`, {
      headers: { Authorization: `Bearer ${ctx.aToken}` },
      data: { courtId: ctx.venue.courts[0].id, startTime: `${nextMondayIso()}T11:00:00+07:00`, durationMinutes: 60, partnerUserIds: [ctx.bId, ctx.cId, ctx.dId] },
    })
    expect(created.status(), await created.text()).toBe(201)
    const played = await created.json()
    for (const tag of ['b', 'c', 'd']) {
      const partnerContext = await browser.newContext()
      const partnerPage = await partnerContext.newPage()
      await loginByApi(partnerPage, email(tag))
      await partnerPage.goto(`/bookings/${played.id}`)
      await expect(partnerPage.getByTestId('partner-share')).toContainText('Chia đều 4 người')
      await expect(partnerPage.getByTestId('partner-others')).toBeVisible()
      await partnerPage.getByTestId('partner-join').click()
      await expect(partnerPage.getByTestId('partner-status')).toHaveText('Sẽ chơi cùng')
      await expect(partnerPage.getByText('Bạn đã nhận lời chơi cùng.')).toBeVisible()
      await expect(partnerPage.getByTestId('partner-join')).toHaveCount(0)
      await partnerContext.close()
    }
    expect(runSql(`SELECT count(*) FROM booking_partners WHERE booking_id = '${played.id}' AND status = 'accepted'`)).toBe('3')
    runSql(`UPDATE booking_items SET start_time = now() - interval '3 hours', end_time = now() - interval '2 hours' WHERE booking_id = '${played.id}';
            UPDATE bookings SET status = 'completed', completed_at = now() WHERE id = '${played.id}'`)

    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, email('a'))
    await page.goto(`/matches/new?booking=${played.id}`)
    await expect(page.getByRole('button', { name: 'Đánh đôi', exact: true })).toHaveClass(/ring-emerald-400/)
    const teammate = page.getByTestId('teammate-select').getByRole('combobox')
    await expect(teammate).toHaveValue(ctx.bId)
    await expect(teammate.locator('option')).toHaveCount(3)
    await expect(page.getByTestId('locked-opponents')).toContainText('E2E Doi C')
    await expect(page.getByTestId('locked-opponents')).toContainText('E2E Doi D')
    await teammate.selectOption(ctx.cId)
    await expect(page.getByTestId('locked-opponents')).toContainText('E2E Doi B')
    await expect(page.getByTestId('locked-opponents')).not.toContainText('E2E Doi C')
    await page.getByRole('button', { name: /Tạo trận/ }).last().click()
    await page.waitForURL(/\/matches\/[0-9a-f-]{36}$/)
    const matchId = page.url().split('/').pop()
    expect(runSql(`SELECT m.match_type || '|' || string_agg(u.full_name || '@' || p.team_no, ',' ORDER BY p.team_no, u.full_name) FROM matches m JOIN match_players p ON p.match_id = m.id JOIN users u ON u.id = p.user_id WHERE m.id = '${matchId}' GROUP BY m.match_type`))
      .toBe('double|E2E Doi A@1,E2E Doi C@1,E2E Doi B@2,E2E Doi D@2')
    assertNoErrors()
  })
})
