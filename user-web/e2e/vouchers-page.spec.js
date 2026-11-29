import { expect, test } from '@playwright/test'
import { createE2eUser, deleteE2eUsers, loginByApi, runSql, SEED_ADMIN_EMAIL, watchRuntimeErrors } from './helpers'

// S10: voucher dễ khám phá — trang chủ dùng voucher thật, trang "Ưu đãi của tôi" có tiến độ điều kiện.
// Dựa trên voucher mẫu của seeder: CHAOBAN10 (ai cũng dùng được), CHAMCHI15 (3 trận có đặt sân), CAOTHU20 (Elo 1300, 4 tuần).
const PLAYER = 'e2e-s10-player@example.com'
const MOBILE = { width: 390, height: 844 }
const API = 'http://127.0.0.1:8080'
const NEW_CODE = 'E2E-S10MOI'

function cleanup() {
  runSql(`DELETE FROM audit_logs WHERE entity_type = 'vouchers' AND entity_id IN (SELECT id FROM vouchers WHERE code = '${NEW_CODE}')`)
  runSql(`DELETE FROM vouchers WHERE code = '${NEW_CODE}'`)
  deleteE2eUsers()
}

test.describe('S10 ưu đãi', () => {
  test.beforeAll(() => {
    cleanup()
    createE2eUser({ tag: 's10-player', name: 'E2E Nguoi Xem Uu Dai' })
    expect(Number(runSql(`SELECT count(*) FROM vouchers WHERE code IN ('CHAOBAN10', 'CHAMCHI15', 'CAOTHU20') AND status = 'active'`))).toBe(3)
  })
  test.afterAll(cleanup)

  test('khách: trang chủ hiện ưu đãi thật, "Xem ưu đãi" mở trang ưu đãi kèm điều kiện và lời nhắc đăng nhập', async ({ page }) => {
    const assertNoErrors = watchRuntimeErrors(page)
    await page.goto('/')
    const strip = page.getByTestId('home-vouchers')
    await expect(strip.getByTestId('home-voucher-CHAOBAN10')).toContainText('Ai cũng dùng được')
    await expect(strip).not.toContainText('khung giờ sáng')
    await strip.getByRole('link', { name: 'Xem ưu đãi' }).click()
    await expect(page).toHaveURL('/uu-dai')
    await expect(page.getByText('Đăng nhập', { exact: true }).first()).toBeVisible()
    await expect(page.getByTestId('voucher-card-CHAMCHI15')).toContainText('3 trận có đặt sân')
    assertNoErrors()
  })

  for (const viewport of [null, MOBILE]) {
    test(`người chơi mới: dùng được ngay CHAOBAN10, CHAMCHI15 nằm ở "sắp mở khoá" với tiến độ 0 / 3 (${viewport ? 'điện thoại' : 'máy tính'})`, async ({ page }) => {
      if (viewport) await page.setViewportSize(viewport)
      const assertNoErrors = watchRuntimeErrors(page)
      await loginByApi(page, PLAYER)
      await page.goto('/profile')
      await page.getByTestId('profile-vouchers').click()
      await expect(page).toHaveURL('/uu-dai')
      await expect(page.getByTestId('vouchers-usable').getByTestId('voucher-card-CHAOBAN10')).toBeVisible()
      const locked = page.getByTestId('vouchers-locked').getByTestId('voucher-card-CHAMCHI15')
      await expect(locked.getByTestId('voucher-progress-booking_matches')).toContainText('0 / 3')
      await expect(page.getByTestId('vouchers-locked').getByTestId('voucher-card-CAOTHU20').getByTestId('voucher-progress-elo')).toContainText('/ 1.300')
      if (viewport) expect(await page.evaluate(() => document.body.scrollWidth)).toBeLessThanOrEqual(viewport.width)
      assertNoErrors()
    })
  }

  test('admin phát hành voucher mới: người chơi đủ điều kiện được báo ở chuông, bấm vào mở trang ưu đãi có voucher đó', async ({ page }) => {
    const admin = await (await page.request.post(`${API}/api/v1/auth/login`, { data: { emailOrPhone: SEED_ADMIN_EMAIL, password: 'Courtly@123' } })).json()
    const created = await page.request.post(`${API}/api/v1/admin/vouchers`, {
      headers: { Authorization: `Bearer ${admin.accessToken}` },
      data: { code: NEW_CODE, name: 'E2E Ưu đãi mới', discountPercent: 12, maxDiscountAmount: 20000,
        validFrom: new Date(Date.now() - 3600000).toISOString(), validUntil: new Date(Date.now() + 7 * 86400000).toISOString() },
    })
    expect(created.status()).toBe(201)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, PLAYER)
    await page.goto('/')
    await page.getByTestId('bell').click()
    const item = page.getByTestId('bell-list').getByRole('listitem').filter({ hasText: NEW_CODE })
    await expect(item).toHaveCount(1)
    await expect(item).toContainText('Bạn có voucher dùng được')
    await expect(item).toContainText('giảm 12%')
    await item.click()
    await expect(page).toHaveURL('/uu-dai')
    await expect(page.getByTestId('vouchers-usable').getByTestId(`voucher-card-${NEW_CODE}`)).toBeVisible()
    assertNoErrors()
  })
})
