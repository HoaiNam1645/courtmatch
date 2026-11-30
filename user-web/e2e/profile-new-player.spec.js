import { expect, test } from '@playwright/test'
import { createE2eUser, deleteE2eUsers, loginByApi } from './helpers'

// S11: người chơi mới thấy Elo khởi điểm 1.000 (khớp trang Phong độ), và mục còn thiếu nhắc trước khu vực chơi, vị trí, lịch rảnh.
const PLAYER = 'e2e-s11-new@example.com'

test.describe('S11 hồ sơ người chơi mới', () => {
  test.beforeAll(() => {
    deleteE2eUsers()
    createE2eUser({ tag: 's11-new', name: 'E2E Nguoi Moi' })
  })
  test.afterAll(deleteE2eUsers)

  test('hồ sơ ghi Elo 1.000, trang Phong độ cũng 1.000; ba mục thiếu đầu tiên là điều kiện để tìm đối tác', async ({ page }) => {
    await loginByApi(page, PLAYER)
    await page.goto('/profile')
    await expect(page.getByText('Điểm kỹ năng Elo').first()).toBeVisible()
    await expect(page.getByText('1.000', { exact: true }).first()).toBeVisible()
    const missing = page.getByText('Còn thiếu:').locator('xpath=..').getByRole('listitem')
    await expect(missing).toHaveCount(3)
    await expect(missing.nth(0)).toHaveText('Thêm khu vực chơi (cần để tìm đối tác)')
    await expect(missing.nth(1)).toHaveText('Ghim vị trí khu vực chơi trên bản đồ (cần để tìm đối tác)')
    await expect(missing.nth(2)).toHaveText('Thiết lập lịch rảnh (cần để tìm đối tác)')

    await page.goto('/profile/preferences')
    await expect(page.getByText('Elo 1.000')).toBeVisible()
    await expect(page.getByText('Chưa có điểm kỹ năng')).toHaveCount(0)

    await page.goto('/performance')
    // Chưa có trận: trang Phong độ không tự bịa số liệu, chỉ hướng dẫn ghi trận đầu tiên.
    await expect(page.getByText('Chưa có dữ liệu thi đấu')).toBeVisible()
  })
})
