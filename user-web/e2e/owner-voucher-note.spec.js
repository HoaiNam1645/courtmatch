import { expect, test } from '@playwright/test'
import {
  createE2eUser, createE2eVenue, deleteE2eUsers, deleteE2eVenues, loginByApi, makeVenueBookable, nextMondayIso, runSql,
  SEED_OWNER_EMAIL, watchRuntimeErrors,
} from './helpers'

// S6: booking dùng voucher -> chủ sân thấy khách trả bao nhiêu và Courtly bù bao nhiêu ở mọi màn liên quan.
const API = 'http://127.0.0.1:8080'
const PLAYER = 'e2e-s6-player@example.com'
const CODE = 'E2ES6GIAM20'
const ctx = {}

function cleanup() {
  runSql(`DELETE FROM notifications WHERE data_json ->> 'bookingId' IN (SELECT b.id::text FROM bookings b JOIN venues v ON v.id = b.venue_id WHERE v.name LIKE 'E2E %')`)
  runSql(`DELETE FROM voucher_redemptions WHERE voucher_id IN (SELECT id FROM vouchers WHERE code = '${CODE}')`)
  deleteE2eVenues()
  runSql(`DELETE FROM vouchers WHERE code = '${CODE}'`)
  deleteE2eUsers()
}

test.describe.serial('S6 chủ sân thấy voucher và khoản Courtly bù', () => {
  test.beforeAll(async ({ request }) => {
    cleanup()
    createE2eUser({ tag: 's6-player', name: 'E2E Khach Voucher' })
    runSql(`INSERT INTO vouchers (id, code, name, discount_percent, valid_from, valid_until, status, created_at, updated_at)
            VALUES (gen_random_uuid(), '${CODE}', 'Giảm 20% thử', 20, now() - interval '1 day', now() + interval '30 days', 'active', now(), now())`)
    const login = async (email) => (await (await request.post(`${API}/api/v1/auth/login`, { data: { emailOrPhone: email, password: 'Courtly@123' } })).json()).accessToken
    ctx.ownerToken = await login(SEED_OWNER_EMAIL)
    ctx.playerToken = await login(PLAYER)
    ctx.venue = await createE2eVenue({ request }, ctx.ownerToken, 'E2E Sân Voucher Chủ Sân')
    makeVenueBookable(ctx.venue.id)
    const created = await request.post(`${API}/api/v1/bookings`, {
      headers: { Authorization: `Bearer ${ctx.playerToken}` },
      data: { courtId: ctx.venue.courts[0].id, startTime: `${nextMondayIso()}T06:00:00+07:00`, durationMinutes: 60, voucherCode: CODE },
    })
    expect(created.status(), await created.text()).toBe(201)
    ctx.booking = await created.json()
  })
  test.afterAll(cleanup)

  test('yêu cầu đặt sân ghi rõ khách trả 96.000đ, Courtly bù 24.000đ', async ({ page }) => {
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, SEED_OWNER_EMAIL)
    await page.goto('/owner/booking-requests')
    await expect(page.getByText(ctx.booking.bookingCode)).toBeVisible()
    await expect(page.getByTestId('owner-voucher-note').filter({ hasText: CODE })).toContainText('khách trả 96.000đ, Courtly bù 24.000đ')
    assertNoErrors()
  })

  test('chi tiết thanh toán sau khi duyệt và chi tiết booking cũng ghi rõ', async ({ page }) => {
    expect((await page.request.post(`${API}/api/v1/owner/booking-requests/${ctx.booking.id}/accept`, { headers: { Authorization: `Bearer ${ctx.ownerToken}` } })).status()).toBe(200)
    const paymentId = runSql(`SELECT id FROM payments WHERE booking_id = '${ctx.booking.id}'`)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, SEED_OWNER_EMAIL)
    await page.goto('/owner/payments?status=awaiting_payment')
    await page.getByRole('button', { name: `Xem chi tiết thanh toán ${ctx.booking.bookingCode}` }).click()
    await expect(page.getByTestId('payment-drawer-amount')).toHaveText('96.000đ')
    await expect(page.getByTestId('owner-voucher-note')).toContainText('Courtly bù 24.000đ')
    expect(paymentId).not.toBe('')

    await page.goto(`/owner/bookings?booking=${ctx.booking.id}`)
    await expect(page.getByTestId('booking-drawer').getByTestId('owner-voucher-note')).toContainText(CODE)
    assertNoErrors()
  })
})
