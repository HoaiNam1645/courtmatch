import { expect, test } from '@playwright/test'
import {
  createE2eUser, createE2eVenue, deleteE2eUsers, deleteE2eVenues, loginByApi, makeVenueBookable, nextMondayIso, runSql,
  SEED_OWNER_EMAIL, watchRuntimeErrors,
} from './helpers'

// S9: trận ghi từ booking (tính Elo) chỉ gồm người liên quan; người bị ghi vào trận rút ra được.
const API = 'http://127.0.0.1:8080'
const ME = 'e2e-s9-me@example.com'
const OTHER = 'e2e-s9-other@example.com'
const MOBILE = { width: 390, height: 844 }
const ctx = {}

function cleanup() {
  runSql(`DELETE FROM matches WHERE created_by IN (SELECT id FROM users WHERE email LIKE 'e2e-s9-%')`)
  deleteE2eVenues()
  deleteE2eUsers()
}

test.describe.serial('S9 người chơi trong trận ghi từ booking', () => {
  test.beforeAll(async ({ request }) => {
    cleanup()
    createE2eUser({ tag: 's9-me', name: 'E2E Nguoi Ghi Tran' })
    createE2eUser({ tag: 's9-other', name: 'E2E Nguoi Duoc Ghi' })
    ctx.meId = runSql(`SELECT id FROM users WHERE email = '${ME}'`)
    ctx.otherId = runSql(`SELECT id FROM users WHERE email = '${OTHER}'`)
    const login = async (email) => (await (await request.post(`${API}/api/v1/auth/login`, { data: { emailOrPhone: email, password: 'Courtly@123' } })).json()).accessToken
    ctx.ownerToken = await login(SEED_OWNER_EMAIL)
    ctx.meToken = await login(ME)
    ctx.venue = await createE2eVenue({ request }, ctx.ownerToken, 'E2E Sân Ghi Trận')
    makeVenueBookable(ctx.venue.id)
    const created = await request.post(`${API}/api/v1/bookings`, {
      headers: { Authorization: `Bearer ${ctx.meToken}` },
      data: { courtId: ctx.venue.courts[0].id, startTime: `${nextMondayIso()}T06:00:00+07:00`, durationMinutes: 60 },
    })
    ctx.booking = await created.json()
    runSql(`UPDATE booking_items SET start_time = now() - interval '3 hours', end_time = now() - interval '2 hours' WHERE booking_id = '${ctx.booking.id}';
            UPDATE bookings SET status = 'completed', completed_at = now() WHERE id = '${ctx.booking.id}'`)
  })
  test.afterAll(cleanup)

  test('chưa có đối tác đã kết nối: ghi trận từ booking giải thích lý do và cho chuyển sang ghi thủ công (điện thoại)', async ({ page }) => {
    await page.setViewportSize(MOBILE)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, ME)
    await page.goto(`/matches/new?booking=${ctx.booking.id}`)
    await page.getByRole('button', { name: /Ghi trận đơn/ }).click().catch(() => {})
    const panel = page.getByTestId('not-enough-players')
    await expect(panel).toContainText('đối tác đã kết nối')
    await panel.getByTestId('switch-manual').click()
    await expect(page.getByTestId('not-enough-players')).toHaveCount(0)
    expect(await page.evaluate(() => document.body.scrollWidth)).toBeLessThanOrEqual(MOBILE.width)
    assertNoErrors()
  })

  test('API từ chối gắn người lạ vào trận từ booking', async ({ request }) => {
    const response = await request.post(`${API}/api/v1/matches`, {
      headers: { Authorization: `Bearer ${ctx.meToken}` },
      data: { bookingId: ctx.booking.id, venueId: ctx.venue.id, matchType: 'single', scheduledAt: new Date(Date.now() - 3 * 3600000).toISOString(), team1UserIds: [ctx.meId], team2UserIds: [ctx.otherId] },
    })
    expect(response.status()).toBe(400)
    expect((await response.json()).message).toContain('đối tác đã kết nối')
  })

  test('người bị ghi vào trận thủ công bấm "Tôi không tham gia trận này": trận hủy, người ghi được báo', async ({ page, browser }) => {
    const created = await page.request.post(`${API}/api/v1/matches`, {
      headers: { Authorization: `Bearer ${ctx.meToken}` },
      data: { bookingId: null, venueId: null, matchType: 'single', scheduledAt: new Date(Date.now() - 3 * 3600000).toISOString(), team1UserIds: [ctx.meId], team2UserIds: [ctx.otherId] },
    })
    const matchId = (await created.json()).id
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, OTHER)
    page.on('dialog', (dialog) => dialog.accept())
    await page.goto(`/matches/${matchId}`)
    await page.getByTestId('match-withdraw').click()
    await expect.poll(() => runSql(`SELECT status FROM matches WHERE id = '${matchId}'`)).toBe('cancelled')
    assertNoErrors()

    const me = await browser.newContext()
    const mePage = await me.newPage()
    await loginByApi(mePage, ME)
    await mePage.goto('/')
    await mePage.getByTestId('bell').click()
    await expect(mePage.getByTestId('bell-list').getByRole('listitem').filter({ hasText: 'Người chơi không tham gia trận' }).first()).toContainText('E2E Nguoi Duoc Ghi')
    await me.close()
  })
})
