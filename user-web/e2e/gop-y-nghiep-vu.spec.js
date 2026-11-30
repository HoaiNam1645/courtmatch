import { expect, test } from '@playwright/test'
import {
  createE2eUser, createE2eVenue, deleteE2eUsers, deleteE2eVenues, loginByApi, makeVenueBookable, nextMondayIso, runSql,
  SEED_ADMIN_EMAIL, SEED_OWNER_EMAIL, watchRuntimeErrors,
} from './helpers'

// Góp ý nghiệp vụ (GOP-Y-NGHIEP-VU-COURTLY.docx): #1 chia tiền với đối tác, #2/#3 hủy kết nối kèm lý do, #4 trận từ booking
// cố định đối thủ, #5/#6 báo sai và sửa tỷ số, #9 admin sửa tài khoản chủ sân, #10 nút gửi thanh toán công nợ, #12 tự cập nhật.
const API = 'http://127.0.0.1:8080'
const A = 'e2e-gy-a@example.com'
const B = 'e2e-gy-b@example.com'
const MOBILE = { width: 390, height: 844 }
const ctx = {}
const vnd = (value) => `${Number(value).toLocaleString('vi-VN')}đ`

function cleanup() {
  runSql(`DELETE FROM matches WHERE created_by IN (SELECT id FROM users WHERE email LIKE 'e2e-gy-%')`)
  runSql("DELETE FROM commission_payment_reports WHERE reference_code LIKE 'E2E-GY%'")
  deleteE2eVenues()
  deleteE2eUsers()
}

async function login(request, email) {
  return (await (await request.post(`${API}/api/v1/auth/login`, { data: { emailOrPhone: email, password: 'Courtly@123' } })).json()).accessToken
}

async function bookWithB(request, time) {
  const created = await request.post(`${API}/api/v1/bookings`, {
    headers: { Authorization: `Bearer ${ctx.aToken}` },
    data: { courtId: ctx.venue.courts[0].id, startTime: `${nextMondayIso()}T${time}:00+07:00`, durationMinutes: 60, partnerUserId: ctx.bId },
  })
  expect(created.status(), await created.text()).toBe(201)
  return created.json()
}

test.describe.serial('Góp ý nghiệp vụ', () => {
  test.beforeAll(async ({ request }) => {
    cleanup()
    createE2eUser({ tag: 'gy-a', name: 'E2E Gop Y A' })
    createE2eUser({ tag: 'gy-b', name: 'E2E Gop Y B' })
    ctx.aId = runSql(`SELECT id FROM users WHERE email = '${A}'`)
    ctx.bId = runSql(`SELECT id FROM users WHERE email = '${B}'`)
    runSql(`INSERT INTO player_connections (user_id, partner_id, status) VALUES ('${ctx.aId}', '${ctx.bId}', 'active'), ('${ctx.bId}', '${ctx.aId}', 'active')`)
    ctx.ownerToken = await login(request, SEED_OWNER_EMAIL)
    ctx.aToken = await login(request, A)
    ctx.bToken = await login(request, B)
    ctx.venue = await createE2eVenue({ request }, ctx.ownerToken, 'E2E Sân Góp Ý')
    makeVenueBookable(ctx.venue.id)
  })
  test.afterAll(cleanup)

  test('#1 B (điện thoại) thấy tiền sân và phần của mình khi chia đều; A thấy phần của B', async ({ page }) => {
    ctx.shared = await bookWithB(page.request, '06:00')
    const payable = Number(runSql(`SELECT (total_amount - coalesce(discount_amount, 0))::int FROM bookings WHERE id = '${ctx.shared.id}'`))
    await page.setViewportSize(MOBILE)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, B)
    await page.goto(`/bookings/${ctx.shared.id}`)
    const share = page.getByTestId('partner-share')
    await expect(share).toContainText(vnd(payable))
    await expect(page.getByTestId('partner-share-amount')).toHaveText(vnd(Math.ceil(payable / 2)))
    await expect(share).toContainText('E2E Gop Y A thanh toán toàn bộ cho chủ sân')
    expect(await page.evaluate(() => document.body.scrollWidth)).toBeLessThanOrEqual(MOBILE.width)
    assertNoErrors()

    const a = await page.context().browser().newContext()
    const aPage = await a.newPage()
    await loginByApi(aPage, A)
    await aPage.goto(`/bookings/${ctx.shared.id}`)
    await expect(aPage.getByTestId('partner-share')).toContainText('Phần của E2E Gop Y B')
    await a.close()
  })

  test('#12 A đang mở chi tiết booking: chủ sân duyệt thì trang tự cập nhật khi quay lại tab, không cần F5', async ({ page }) => {
    await loginByApi(page, A)
    await page.goto(`/bookings/${ctx.shared.id}`)
    await expect(page.getByTestId('owner-deadline')).toBeVisible()
    const accepted = await page.request.post(`${API}/api/v1/owner/booking-requests/${ctx.shared.id}/accept`, { headers: { Authorization: `Bearer ${ctx.ownerToken}` } })
    expect(accepted.status()).toBe(200)
    await page.evaluate(() => window.dispatchEvent(new Event('focus')))
    await expect(page.getByTestId('owner-deadline')).toHaveCount(0)
    await expect(page.getByText('Chủ sân đã duyệt, chờ thanh toán')).toBeVisible()
    await expect(page.getByRole('link', { name: 'Xem hướng dẫn thanh toán' }).or(page.getByRole('button', { name: 'Xem hướng dẫn thanh toán' })).first()).toBeVisible()
  })

  test('#4 + #5: ghi trận từ booking hai người: đối thủ cố định là B, mặc định đánh đơn; A ghi tỷ số xong không thấy "Báo kết quả sai"', async ({ page }) => {
    const played = await bookWithB(page.request, '07:00')
    await page.request.post(`${API}/api/v1/bookings/${played.id}/partner-response`, { headers: { Authorization: `Bearer ${ctx.bToken}` }, data: { join: true } })
    runSql(`UPDATE booking_items SET start_time = now() - interval '3 hours', end_time = now() - interval '2 hours' WHERE booking_id = '${played.id}';
            UPDATE bookings SET status = 'completed', completed_at = now() WHERE id = '${played.id}'`)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, A)
    await page.goto(`/matches/new?booking=${played.id}`)
    await expect(page.getByTestId('source-hint')).toContainText('được tính Elo')
    await expect(page.getByTestId('locked-opponent')).toContainText('E2E Gop Y B')
    await expect(page.getByTestId('locked-opponent').getByRole('combobox')).toBeDisabled()
    await page.getByRole('button', { name: 'Nhập thủ công' }).click()
    await expect(page.getByTestId('source-hint')).toContainText('không tính Elo')
    await page.getByRole('button', { name: 'Từ booking' }).click()
    await page.getByRole('button', { name: /Tạo trận|Ghi trận/ }).last().click()
    await page.waitForURL(/\/matches\/[0-9a-f-]{36}$/)
    ctx.matchId = page.url().split('/').pop()
    expect(runSql(`SELECT match_type || '|' || count(*) FROM matches m JOIN match_players p ON p.match_id = m.id WHERE m.id = '${ctx.matchId}' GROUP BY match_type`)).toBe('single|2')

    await page.getByTestId('score-submit').click()
    await expect(page.getByText('Bạn đã ghi tỷ số; đang chờ đối thủ xác nhận')).toBeVisible()
    await expect(page.getByRole('button', { name: 'Báo kết quả sai' })).toHaveCount(0)
    assertNoErrors()
  })

  test('#6 B báo sai kèm lý do; A thấy lý do, hạn tự hủy và cách xử lý; tỷ số sai luật báo ngay set nào; sửa xong B xác nhận lại được', async ({ page, browser }) => {
    const b = await browser.newContext()
    const bPage = await b.newPage()
    await loginByApi(bPage, B)
    await bPage.goto(`/matches/${ctx.matchId}`)
    await bPage.getByPlaceholder('Mô tả điểm chưa chính xác').fill('Set 2 mình thắng 21-19')
    await bPage.getByRole('button', { name: 'Báo kết quả sai' }).click()
    await expect(bPage.getByTestId('match-dispute-next')).toContainText('Đang chờ người tạo trận sửa tỷ số')

    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, A)
    await page.goto(`/matches/${ctx.matchId}`)
    const banner = page.getByTestId('match-dispute-banner')
    await expect(banner).toContainText('Lý do: Set 2 mình thắng 21-19')
    await expect(page.getByTestId('match-dispute-next')).toContainText('sửa lại tỷ số')
    await expect(page.getByTestId('match-dispute-deadline')).toContainText('trận tự hủy')
    await page.getByLabel('Điểm đội 1 set 1').fill('22')
    await page.getByLabel('Điểm đội 2 set 1').fill('18')
    await expect(page.getByTestId('score-problem')).toHaveText('Set 1: tỷ số 22-18 không đúng luật cầu lông.')
    await expect(page.getByTestId('score-submit')).toBeDisabled()
    await page.getByLabel('Điểm đội 2 set 1').fill('20')
    await page.getByLabel('Điểm đội 1 set 2').fill('19')
    await page.getByLabel('Điểm đội 2 set 2').fill('21')
    await expect(page.getByTestId('score-problem')).toContainText('chọn 3 set')
    await page.getByRole('button', { name: '3 set' }).click()
    await page.getByLabel('Điểm đội 1 set 3').fill('21')
    await page.getByLabel('Điểm đội 2 set 3').fill('15')
    await expect(page.getByTestId('score-problem')).toHaveCount(0)
    await page.getByTestId('score-submit').click()
    await expect(page.getByTestId('match-dispute-banner')).toHaveCount(0)
    assertNoErrors()

    // B đang mở trang: tự cập nhật khi quay lại tab, thấy nút xác nhận lại.
    await bPage.evaluate(() => window.dispatchEvent(new Event('focus')))
    await expect(bPage.getByRole('button', { name: 'Kết quả chính xác' })).toBeVisible()
    await b.close()
  })

  test('#2/#3 A hủy kết nối với B (điện thoại): bắt nhập lý do; B được báo kèm lý do; cả hai không còn trong danh sách đối tác', async ({ page, browser }) => {
    await page.setViewportSize(MOBILE)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, A)
    await page.goto('/partners/connections')
    await page.getByTestId(`remove-${ctx.bId}`).click()
    const dialog = page.getByTestId('remove-connection-dialog')
    await expect(dialog).toContainText('E2E Gop Y B sẽ nhận thông báo')
    expect(await page.evaluate(() => document.body.scrollWidth)).toBeLessThanOrEqual(MOBILE.width)
    await page.getByTestId('remove-connection-confirm').click()
    await expect(dialog.getByRole('alert')).toHaveText('Vui lòng nhập lý do (ít nhất 5 ký tự).')
    await page.getByTestId('remove-connection-reason').fill('Mình chuyển sang khu vực khác')
    await page.getByTestId('remove-connection-confirm').click()
    await expect(page.getByTestId('connection-notice')).toContainText('Đã hủy kết nối với E2E Gop Y B')
    await expect(page.getByTestId(`remove-${ctx.bId}`)).toHaveCount(0)
    expect(runSql(`SELECT string_agg(status, ',') FROM player_connections WHERE (user_id = '${ctx.aId}' AND partner_id = '${ctx.bId}') OR (user_id = '${ctx.bId}' AND partner_id = '${ctx.aId}')`)).toBe('removed,removed')
    assertNoErrors()

    const b = await browser.newContext()
    const bPage = await b.newPage()
    await loginByApi(bPage, B)
    await bPage.goto('/')
    await bPage.getByTestId('bell').click()
    await expect(bPage.getByTestId('bell-list').getByRole('listitem').filter({ hasText: 'Đối tác đã hủy kết nối' }).first()).toContainText('Mình chuyển sang khu vực khác')
    await bPage.goto('/partners/connections')
    await expect(bPage.getByText('Bạn chưa có đối tác đã kết nối')).toBeVisible()
    await b.close()
  })

  test('#10 chủ sân gửi đủ thanh toán công nợ: nút gửi biến mất, hiện số tiền đang chờ Courtly xác nhận', async ({ page }) => {
    const bookings = [ctx.shared]
    bookings.forEach((booking) => runSql(`
      UPDATE bookings SET status = 'completed', completed_at = now() WHERE id = '${booking.id}';
      INSERT INTO booking_commissions (booking_id, owner_id, gross_amount, fee_type, fee_value, commission_amount, status, calculated_at, due_at)
      SELECT b.id, v.owner_id, b.total_amount, 'fixed', 14000, 14000, 'due', now() - interval '3 days', now() + interval '3 days'
      FROM bookings b JOIN venues v ON v.id = b.venue_id WHERE b.id = '${booking.id}'`))
    const payable = Number(runSql(`SELECT coalesce(sum(commission_amount), 0)::int FROM booking_commissions c WHERE c.owner_id = (SELECT id FROM users WHERE email = '${SEED_OWNER_EMAIL}') AND c.status IN ('pending','due','adjusted') AND c.settlement_id IS NULL`))
      - Number(runSql(`SELECT coalesce(sum(amount), 0)::int FROM commission_payment_reports r WHERE r.owner_id = (SELECT id FROM users WHERE email = '${SEED_OWNER_EMAIL}') AND r.status = 'pending_review' AND r.settlement_id IS NULL`))
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, SEED_OWNER_EMAIL)
    await page.goto('/owner/finance?tab=debt')
    await page.getByTestId('pay-debt').click()
    const dialog = page.getByTestId('commission-payment-dialog')
    await dialog.getByLabel('Số tiền đã thanh toán').fill(String(payable))
    await dialog.getByLabel('Mã tham chiếu giao dịch').fill('E2E-GY-1')
    await dialog.getByRole('button', { name: 'Gửi thông tin thanh toán' }).click()
    await expect(dialog).toHaveCount(0)
    await expect(page.getByTestId('pay-debt')).toHaveCount(0)
    await expect(page.getByTestId('debt-pending')).toContainText('đang chờ Courtly xác nhận')
    await page.reload()
    await expect(page.getByTestId('pay-debt')).toHaveCount(0)
    assertNoErrors()
  })

  test('#9 admin sửa thông tin chủ sân: lưu khi có thay đổi, cảnh báo khi đổi email, chủ sân được báo', async ({ page, request }) => {
    const before = runSql(`SELECT full_name || '|' || phone FROM users WHERE email = '${SEED_OWNER_EMAIL}'`).split('|')
    const adminToken = await login(request, SEED_ADMIN_EMAIL)
    const restore = () => request.put(`${API}/api/v1/admin/owner/account`, { headers: { Authorization: `Bearer ${adminToken}` }, data: { fullName: before[0], email: SEED_OWNER_EMAIL, phone: before[1] } })
    try {
      const assertNoErrors = watchRuntimeErrors(page)
      await loginByApi(page, SEED_ADMIN_EMAIL)
      await page.goto('/admin/owner')
      await page.getByTestId('owner-edit-open').click()
      const form = page.getByTestId('owner-edit-form')
      await expect(form.getByLabel('Họ tên chủ sân')).toHaveValue(before[0])
      await expect(page.getByTestId('owner-edit-save')).toBeDisabled()
      await form.getByLabel('Email chủ sân').fill('e2e-gy-owner-new@example.com')
      await expect(page.getByTestId('owner-edit-email-warning')).toContainText('đăng nhập bằng email mới')
      await form.getByLabel('Email chủ sân').fill(SEED_OWNER_EMAIL)
      await expect(page.getByTestId('owner-edit-email-warning')).toHaveCount(0)
      await form.getByLabel('Họ tên chủ sân').fill('E2E Chủ Sân Đã Sửa')
      await page.getByTestId('owner-edit-save').click()
      await expect(form).toHaveCount(0)
      await expect(page.getByTestId('owner-name')).toContainText('E2E Chủ Sân Đã Sửa')
      expect(runSql(`SELECT full_name FROM users WHERE email = '${SEED_OWNER_EMAIL}'`)).toBe('E2E Chủ Sân Đã Sửa')
      assertNoErrors()

      const owner = await page.context().browser().newContext()
      const ownerPage = await owner.newPage()
      await loginByApi(ownerPage, SEED_OWNER_EMAIL)
      await ownerPage.goto('/notifications')
      await expect(ownerPage.getByText('Tài khoản của bạn vừa được cập nhật').first()).toBeVisible()
      await owner.close()
    } finally {
      await restore()
      runSql(`DELETE FROM notifications WHERE type = 'account_update' AND user_id = (SELECT id FROM users WHERE email = '${SEED_OWNER_EMAIL}')`)
    }
  })
})
