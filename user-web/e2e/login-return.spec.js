import { expect, test } from '@playwright/test'
import { SEED_ADMIN_EMAIL, SEED_OWNER_EMAIL, watchRuntimeErrors } from './helpers'

// S11: khách gặp trang cần đăng nhập thấy lời nhắc đúng ngữ cảnh, có thanh điều hướng; đăng nhập xong quay lại đúng trang.
const PLAYER = 'an.nguyen@example.com'
const MOBILE = { width: 390, height: 844 }

async function submitLogin(page, email) {
  await page.locator('[name="courtly_login_email"]').fill(email)
  await page.locator('[name="courtly_login_password"]').fill('Courtly@123')
  await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click()
}

test.describe('S11 đăng nhập rồi quay lại trang đang xem', () => {
  const gates = [
    ['/bookings', 'Đăng nhập để xem lịch đặt sân'],
    ['/matches', 'Đăng nhập để xem trận đấu'],
    ['/partners/requests', 'Đăng nhập để tìm đối tác'],
    ['/performance', 'Đăng nhập để xem phong độ'],
    ['/bao-cao', 'Đăng nhập để xem báo cáo'],
    ['/profile/edit', 'Đăng nhập để xem hồ sơ'],
  ]
  for (const [path, title] of gates) {
    test(`khách mở ${path}: lời nhắc "${title}", có thanh điều hướng, link đăng nhập giữ trang`, async ({ page }) => {
      await page.setViewportSize(MOBILE)
      await page.goto(path)
      await expect(page.getByTestId('guest-gate').getByRole('heading')).toHaveText(title)
      await expect(page.getByTestId('bottom-nav')).toBeVisible()
      await expect(page.getByTestId('guest-gate-login')).toHaveAttribute('href', `/login?next=${encodeURIComponent(path)}`)
    })
  }

  test('người chơi: từ lời nhắc ở /bookings đăng nhập xong quay về /bookings, không về trang chủ', async ({ page }) => {
    const assertNoErrors = watchRuntimeErrors(page)
    await page.goto('/bookings')
    await page.getByTestId('guest-gate-login').click()
    await submitLogin(page, PLAYER)
    await expect(page).toHaveURL('/bookings')
    await expect(page.getByTestId('guest-gate')).toHaveCount(0)
    assertNoErrors()
  })

  test('người chơi đang chọn giờ ở trang sân bấm "Đăng nhập" trên thanh đầu: quay lại đúng trang sân', async ({ page }) => {
    await page.goto('/san/san-cau-long-hai-chau')
    await page.getByTestId('header-login').click()
    await expect(page).toHaveURL('/login?next=%2Fsan%2Fsan-cau-long-hai-chau')
    await submitLogin(page, PLAYER)
    await expect(page).toHaveURL('/san/san-cau-long-hai-chau')
  })

  test('bước xác nhận đặt sân: đăng nhập xong quay lại đúng bước, lựa chọn sân và giờ còn nguyên', async ({ page }) => {
    await page.goto('/')
    await page.evaluate(() => window.sessionStorage.setItem('courtly_pending_booking', JSON.stringify({ venueName: 'Sân Cầu Lông Hải Châu', courtName: 'Sân A' })))
    await page.goto('/booking/checkout')
    await expect(page.getByTestId('guest-gate').getByRole('heading')).toHaveText('Đăng nhập để đặt sân')
    await page.getByTestId('guest-gate-login').click()
    await submitLogin(page, PLAYER)
    await expect(page).toHaveURL('/booking/checkout')
    expect(await page.evaluate(() => window.sessionStorage.getItem('courtly_pending_booking'))).toContain('Sân Cầu Lông Hải Châu')
  })

  test('chủ sân và quản trị viên không bị đưa vào trang người chơi; chủ sân về đúng trang quản lý đã mở', async ({ page }) => {
    await page.goto('/login?next=%2Fbookings')
    await submitLogin(page, SEED_OWNER_EMAIL)
    await expect(page).toHaveURL('/owner')
    await page.evaluate(() => window.localStorage.clear())
    await page.goto('/login?next=%2Fowner%2Fpayments')
    await submitLogin(page, SEED_OWNER_EMAIL)
    await expect(page).toHaveURL('/owner/payments')
    await page.evaluate(() => window.localStorage.clear())
    await page.goto('/login?next=%2Fowner%2Fpayments')
    await submitLogin(page, SEED_ADMIN_EMAIL)
    await expect(page).toHaveURL('/admin')
  })

  test('next trỏ ra trang ngoài hoặc trang đăng nhập bị bỏ qua: về trang chủ', async ({ page }) => {
    for (const next of ['//evil.example.com', 'https://evil.example.com', '/login']) {
      await page.evaluate(() => window.localStorage.clear()).catch(() => {})
      await page.goto(`/login?next=${encodeURIComponent(next)}`)
      await submitLogin(page, PLAYER)
      await expect(page).toHaveURL('/')
    }
  })

  test('khách xem các trang công khai và trang cần đăng nhập không gọi API nào bị từ chối (401/403)', async ({ page }) => {
    const refused = []
    page.on('response', (response) => { if ([401, 403].includes(response.status())) refused.push(`${response.status()} ${response.url()}`) })
    for (const path of ['/', '/san/san-cau-long-hai-chau', '/uu-dai', '/ban-do', '/partners', '/bookings', '/matches', '/profile', '/performance', '/booking/checkout']) {
      await page.goto(path)
      await page.waitForLoadState('networkidle')
    }
    expect(refused).toEqual([])
  })
})
