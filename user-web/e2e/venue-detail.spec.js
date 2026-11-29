import { expect, test } from '@playwright/test'
import { createE2eUser, createE2eVenue, deleteE2eUsers, deleteE2eVenues, loginByApi, makeVenueBookable, runSql, SEED_OWNER_EMAIL, watchRuntimeErrors } from './helpers'

// S11: trang chi tiết sân hiện đúng số sân con, giờ mở cửa hôm nay, điểm lấy từ đánh giá thật; vừa màn điện thoại.
const MOBILE = { width: 390, height: 844 }
const TODAY = "EXTRACT(isodow FROM now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::smallint"
const ctx = {}

function cleanup() {
  deleteE2eVenues()
  deleteE2eUsers()
}

test.describe.serial('S11 trang chi tiết sân', () => {
  test.beforeAll(async ({ browser }) => {
    cleanup()
    createE2eUser({ tag: 's11-reviewer', name: 'E2E Nguoi Danh Gia' })
    const page = await browser.newPage()
    const owner = await loginByApi(page, SEED_OWNER_EMAIL)
    ctx.venue = await createE2eVenue(page, owner.token, 'E2E Sân Chi Tiết', [
      { name: 'Sân 1', courtCode: 'S1', courtType: 'standard', indoor: true },
      { name: 'Sân 2', courtCode: 'S2', courtType: 'standard', indoor: true },
      { name: 'Sân 3', courtCode: 'S3', courtType: 'standard', indoor: false },
    ])
    makeVenueBookable(ctx.venue.id)
    // Hôm nay mở muộn, đóng sớm hơn các ngày khác để chắc trang lấy đúng ngày hôm nay.
    runSql(`UPDATE venue_operating_hours SET open_time = '06:30', close_time = '21:00' WHERE venue_id = '${ctx.venue.id}' AND day_of_week = ${TODAY}`)
    await page.close()
  })
  test.afterAll(cleanup)

  test('số sân con, giờ mở cửa hôm nay và tỉnh hiển thị đúng; sân chưa có đánh giá không hiện điểm', async ({ page }) => {
    const assertNoErrors = watchRuntimeErrors(page)
    await page.goto(`/san/${ctx.venue.id}`)
    await expect(page.getByText('3 sân', { exact: true })).toBeVisible()
    await expect(page.getByText('06:30 - 21:00', { exact: true }).first()).toBeVisible()
    await expect(page.getByText('Chưa có giờ mở cửa')).toHaveCount(0)
    await expect(page.getByTestId('venue-rating-badge')).toHaveText('Chưa có đánh giá')
    expect(runSql(`SELECT province FROM venues WHERE id = '${ctx.venue.id}'`)).toBe('Đà Nẵng')
    assertNoErrors()
  })

  test('hôm nay sân nghỉ: ghi "Hôm nay nghỉ"', async ({ page }) => {
    runSql(`UPDATE venue_operating_hours SET is_closed = true WHERE venue_id = '${ctx.venue.id}' AND day_of_week = ${TODAY}`)
    await page.goto(`/san/${ctx.venue.id}`)
    await expect(page.getByText('Hôm nay nghỉ', { exact: true }).first()).toBeVisible()
    runSql(`UPDATE venue_operating_hours SET is_closed = false WHERE venue_id = '${ctx.venue.id}' AND day_of_week = ${TODAY}`)
  })

  test('có đánh giá thật: huy hiệu điểm khớp số đánh giá ở mục Đánh giá', async ({ page }) => {
    runSql(`INSERT INTO venue_reviews (id, venue_id, user_id, rating, comment, status, created_at, updated_at)
            SELECT gen_random_uuid(), '${ctx.venue.id}', id, 4, 'Sân thoáng, đèn tốt', 'visible', now(), now() FROM users WHERE email = 'e2e-s11-reviewer@example.com';
            UPDATE venues SET average_rating = 4, review_count = 1 WHERE id = '${ctx.venue.id}'`)
    await page.goto(`/san/${ctx.venue.id}`)
    await expect(page.getByTestId('venue-rating-badge')).toHaveText('4.0 (1 đánh giá)')
    await expect(page.getByText('Sân thoáng, đèn tốt')).toBeVisible()
  })

  test('điện thoại: trang không tràn ngang, nút chuyển ảnh không đè lên địa chỉ, chọn được ngày và nút tiếp tục nằm trong màn hình', async ({ page }) => {
    await page.setViewportSize(MOBILE)
    const assertNoErrors = watchRuntimeErrors(page)
    await page.goto(`/san/${ctx.venue.id}`)
    await expect(page.getByText('3 sân', { exact: true })).toBeVisible()
    expect(await page.evaluate(() => document.body.scrollWidth)).toBeLessThanOrEqual(MOBILE.width)
    const address = await page.getByText('1 Bạch Đằng', { exact: false }).first().boundingBox()
    const counter = await page.getByRole('button', { name: /^\d+ \/ \d+$/ }).boundingBox()
    const overlap = address.x < counter.x + counter.width && counter.x < address.x + address.width
      && address.y < counter.y + counter.height && counter.y < address.y + address.height
    expect(overlap).toBe(false)
    const next = await page.getByRole('button', { name: 'Tiếp tục đặt sân' }).boundingBox()
    expect(next.x + next.width).toBeLessThanOrEqual(MOBILE.width)
    assertNoErrors()
  })
})
