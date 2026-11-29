import { expect, test } from '@playwright/test'
import { createE2eUser, deleteE2eUsers, loginByApi, runSql, SEED_ADMIN_EMAIL, watchRuntimeErrors } from './helpers'

// S8: người chơi báo cáo người chơi khác và đánh giá đối tác mình nhận được; admin thấy báo cáo với nhãn tiếng Việt.
const ME = 'e2e-s8-me@example.com'
const OTHER = 'e2e-s8-other@example.com'
const MOBILE = { width: 390, height: 844 }
const ids = {}

function cleanup() {
  runSql(`DELETE FROM notifications WHERE data_json ->> 'reportId' IN (SELECT id::text FROM reports WHERE reporter_id IN (SELECT id FROM users WHERE email LIKE 'e2e-s8-%'))`)
  runSql(`DELETE FROM reports WHERE reporter_id IN (SELECT id FROM users WHERE email LIKE 'e2e-s8-%')`)
  runSql(`DELETE FROM partner_reviews WHERE reviewer_id IN (SELECT id FROM users WHERE email LIKE 'e2e-s8-%')`)
  deleteE2eUsers()
}

test.describe.serial('S8 người chơi báo cáo', () => {
  test.beforeAll(() => {
    cleanup()
    createE2eUser({ tag: 's8-me', name: 'E2E Nguoi Bao Cao' })
    createE2eUser({ tag: 's8-other', name: 'E2E Nguoi Bi Bao Cao' })
    ids.me = runSql(`SELECT id FROM users WHERE email = '${ME}'`)
    ids.other = runSql(`SELECT id FROM users WHERE email = '${OTHER}'`)
    ids.review = runSql(`INSERT INTO partner_reviews (id, reviewer_id, reviewed_user_id, rating, comment, status, created_at)
      VALUES (gen_random_uuid(), '${ids.other}', '${ids.me}', 1, 'Chơi ăn gian, bỏ trận giữa chừng', 'visible', now()) RETURNING id`).split('\n')[0]
  })
  test.afterAll(cleanup)

  test('xem trang đánh giá của người khác (điện thoại): báo cáo người chơi với lý do có sẵn', async ({ page }) => {
    await page.setViewportSize(MOBILE)
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, ME)
    await page.goto(`/partners/${ids.other}/reviews`)
    await page.getByTestId('report-player').click()
    const dialog = page.getByTestId('report-dialog')
    await expect(dialog).toContainText('Báo cáo E2E Nguoi Bi Bao Cao')
    await dialog.getByLabel('Hẹn chơi nhưng không đến').check()
    await dialog.getByTestId('report-submit').click()
    await expect(dialog.getByTestId('report-done')).toBeVisible()
    expect(runSql(`SELECT reason || '|' || status FROM reports WHERE reporter_id = '${ids.me}' AND target_type = 'user'`)).toBe('no_show|pending')
    expect(await page.evaluate(() => document.body.scrollWidth)).toBeLessThanOrEqual(MOBILE.width)
    assertNoErrors()
  })

  test('xem trang đánh giá của chính mình: báo cáo một đánh giá sai sự thật; lý do khác bắt buộc mô tả', async ({ page }) => {
    const assertNoErrors = watchRuntimeErrors(page, { ignoredUrls: ['/api/v1/reports'] })
    await loginByApi(page, ME)
    await page.goto(`/partners/${ids.me}/reviews`)
    await expect(page.getByTestId('report-player')).toHaveCount(0)
    await page.getByTestId(`report-review-${ids.review}`).click()
    const dialog = page.getByTestId('report-dialog')
    await dialog.getByLabel('Lý do khác').check()
    await dialog.getByTestId('report-description').fill('ngắn')
    await dialog.getByTestId('report-submit').click()
    await expect(dialog.getByRole('alert')).toContainText('ít nhất 10 ký tự')
    await dialog.getByLabel('Sai sự thật').check()
    await dialog.getByTestId('report-submit').click()
    await expect(dialog.getByTestId('report-done')).toBeVisible()
    assertNoErrors()
  })

  test('admin được báo và thấy lý do bằng tiếng Việt ở danh sách báo cáo người dùng', async ({ page }) => {
    const assertNoErrors = watchRuntimeErrors(page)
    await loginByApi(page, SEED_ADMIN_EMAIL)
    await page.goto('/admin')
    await page.getByTestId('bell').click()
    const notice = page.getByTestId('bell-list').getByRole('listitem').filter({ hasText: 'Báo cáo người chơi mới' }).filter({ hasText: 'E2E Nguoi Bi Bao Cao' }).first()
    await expect(notice).toContainText('Hẹn chơi nhưng không đến')
    await expect(notice).toContainText('Báo cáo vi phạm')
    await notice.getByRole('button').click()
    await expect(page).toHaveURL('/admin/user-reports')
    await expect(page.getByTestId('report-reason').filter({ hasText: 'Hẹn chơi nhưng không đến' }).first()).toBeVisible()
    assertNoErrors()
  })
})
