import { expect, test } from '@playwright/test'
import { runSql, watchRuntimeErrors } from './helpers'

// Thư thật không gửi ở môi trường test: sau khi đăng ký, đặt mã đã biết (bcrypt của 135790) vào yêu cầu xác minh
// vừa tạo. Mọi bước còn lại đi đúng giao diện người dùng thật.
const KNOWN_CODE = '135790'
const KNOWN_CODE_HASH = '$2a$10$44eZk/dz8/nBV./U0U88/OpFL1vzIsFm5pIqS6vhn/uk5xzrttLBy'
const EMAIL = 'e2e-register-flow@example.com'
const MOBILE = { width: 390, height: 844 }

function deleteRegisteredUser() {
  runSql(`
    DELETE FROM audit_logs WHERE actor_id IN (SELECT id FROM users WHERE email = '${EMAIL}');
    DELETE FROM users WHERE email = '${EMAIL}';`)
}

function setKnownCode() {
  runSql(`UPDATE email_verification_requests SET verification_hash = '${KNOWN_CODE_HASH}'
          WHERE user_id = (SELECT id FROM users WHERE email = '${EMAIL}') AND used_at IS NULL`)
}

async function fillRegisterForm(page) {
  await page.goto('/register')
  await page.locator('[name="courtly_register_name"]').fill('Nguoi Dung Moi')
  await page.locator('[name="courtly_register_email"]').fill(EMAIL)
  await page.locator('[name="courtly_register_phone"]').fill('0907779990')
  await page.locator('[name="courtly_register_password"]').fill('Courtly@123')
  await page.locator('[name="courtly_register_confirm_password"]').fill('Courtly@123')
  await page.getByRole('button', { name: 'Đăng ký', exact: true }).click()
}

async function typeCode(page, code) {
  for (let index = 0; index < 6; index += 1) {
    await page.getByLabel(`Chữ số ${index + 1}`).fill(code[index])
  }
}

test.describe('2.1.1 đăng ký tài khoản mới đi hết luồng xác minh email', () => {
  test.beforeEach(deleteRegisteredUser)
  test.afterAll(deleteRegisteredUser)

  for (const viewport of [null, MOBILE]) {
    const label = viewport ? 'điện thoại' : 'máy tính'
    test(`đăng ký, nhập sai rồi nhập đúng mã, vào được hệ thống (${label})`, async ({ page }) => {
      if (viewport) await page.setViewportSize(viewport)
      const assertNoRuntimeErrors = watchRuntimeErrors(page, { ignoredUrls: ['/api/v1/auth/verify-email'] })
      await fillRegisterForm(page)

      await expect(page).toHaveURL('/register/verify')
      await expect(page.getByRole('heading', { name: 'Xác minh email' })).toBeVisible()
      // Email được che một phần, người dùng vẫn nhận ra địa chỉ của mình.
      await expect(page.getByText(/@example\.com/)).toBeVisible()
      await expect(page.getByLabel('Chữ số 1')).toBeVisible()
      expect(runSql(`SELECT status FROM users WHERE email = '${EMAIL}'`)).toBe('pending')

      setKnownCode()
      await typeCode(page, '000000')
      await page.getByRole('button', { name: /Kích hoạt tài khoản/ }).click()
      await expect(page.getByRole('alert')).toBeVisible()
      expect(runSql(`SELECT status FROM users WHERE email = '${EMAIL}'`)).toBe('pending')

      await typeCode(page, KNOWN_CODE)
      await page.getByRole('button', { name: /Kích hoạt tài khoản/ }).click()
      await expect(page).toHaveURL('/')
      // Header điện thoại chỉ hiện chữ cái đầu, máy tính hiện cả tên; cả hai đều trỏ tới hồ sơ của người vừa đăng ký.
      await expect(page.locator('header a[href="/profile"]').filter({ hasText: /^N/ })).toBeVisible()
      expect(await page.evaluate(() => JSON.parse(localStorage.getItem('courtly_cached_user')).name)).toBe('Nguoi Dung Moi')
      expect(runSql(`SELECT status FROM users WHERE email = '${EMAIL}'`)).toBe('active')
      if (viewport) {
        expect(await page.evaluate(() => document.body.scrollWidth)).toBeLessThanOrEqual(viewport.width)
      }
      assertNoRuntimeErrors()
    })
  }

  test('đăng nhập khi chưa xác minh thì được đưa sang màn nhập mã và màn đó hiển thị đúng', async ({ page }) => {
    const assertNoRuntimeErrors = watchRuntimeErrors(page, { ignoredUrls: ['/api/v1/auth/login'] })
    await fillRegisterForm(page)
    await expect(page).toHaveURL('/register/verify')

    await page.evaluate(() => window.sessionStorage.clear())
    await page.goto('/login')
    await page.locator('[name="courtly_login_email"]').fill(EMAIL)
    await page.locator('[name="courtly_login_password"]').fill('Courtly@123')
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click()
    await expect(page).toHaveURL('/register/verify')
    await expect(page.getByLabel('Chữ số 1')).toBeVisible()

    setKnownCode()
    await typeCode(page, KNOWN_CODE)
    await page.getByRole('button', { name: /Kích hoạt tài khoản/ }).click()
    await expect(page).toHaveURL('/')
    assertNoRuntimeErrors()
  })

  test('mở thẳng /register/verify khi chưa đăng ký thì thấy hướng dẫn, không trắng trang', async ({ page }) => {
    const assertNoRuntimeErrors = watchRuntimeErrors(page)
    await page.goto('/register/verify')
    await expect(page.getByText('Chưa có yêu cầu nào')).toBeVisible()
    await expect(page.getByRole('link', { name: /Về trang đăng ký/ })).toBeVisible()
    assertNoRuntimeErrors()
  })
})

test('trang chủ: đặt lại bộ lọc sân không làm sập trang', async ({ page }) => {
  const assertNoRuntimeErrors = watchRuntimeErrors(page)
  await page.goto('/')
  await page.getByRole('button', { name: /Bộ lọc/ }).first().click()
  await page.getByRole('button', { name: 'Đặt lại', exact: true }).click()
  await expect(page.getByRole('heading', { name: /Gần bạn và còn lịch đẹp/ })).toBeVisible()
  assertNoRuntimeErrors()
})
