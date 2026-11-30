import { expect, test } from '@playwright/test'
import {
  createE2eVenue,
  deleteE2eVenues,
  loginByApi,
  makeVenueBookable,
  runSql,
  SEED_OWNER_EMAIL,
  watchRuntimeErrors,
} from './helpers'

const API_BASE_URL = 'http://127.0.0.1:8080'
const VENUE_NAME = 'E2E Sân Khám Phá'
const ctx = {}

function isVenueSearch(response, predicate = () => true) {
  if (response.request().method() !== 'GET') return false
  const url = new URL(response.url())
  return url.pathname === '/api/v1/venues' && predicate(url.searchParams)
}

function tomorrowLabel() {
  const date = new Date()
  date.setDate(date.getDate() + 1)
  return `${String(date.getDate()).padStart(2, '0')}/${String(date.getMonth() + 1).padStart(2, '0')}`
}

test.describe.serial('2.1.13-2.1.27 tìm kiếm và xem sân', () => {
  test.beforeAll(async ({ browser }) => {
    deleteE2eVenues()
    const page = await browser.newPage()
    const owner = await loginByApi(page, SEED_OWNER_EMAIL)
    ctx.venue = await createE2eVenue(page, owner.token, VENUE_NAME)
    makeVenueBookable(ctx.venue.id)
    runSql(`
      INSERT INTO venue_images (venue_id, image_url, caption, display_order, is_cover)
      VALUES
        ('${ctx.venue.id}', 'https://images.unsplash.com/photo-1626224583764-f87db24ac4ea', 'Toàn cảnh sân E2E', 0, true),
        ('${ctx.venue.id}', 'https://images.unsplash.com/photo-1613918431703-aa50889e3be9', 'Khu thi đấu E2E', 1, false)
    `)
    await page.close()
  })

  test.afterAll(() => deleteE2eVenues())

  test('2.1.13, 2.1.19, 2.1.21, 2.1.22: tìm kiếm và bộ lọc khớp request lẫn kết quả UI', async ({ page }) => {
    const assertNoErrors = watchRuntimeErrors(page)
    await page.goto('/')

    const searchResponse = page.waitForResponse((response) => isVenueSearch(response, (params) => params.get('q') === VENUE_NAME))
    await page.getByPlaceholder('Tìm tên sân, quận hoặc địa chỉ').fill(VENUE_NAME)
    const searchPayload = await (await searchResponse).json()
    expect(searchPayload.content.map((venue) => venue.name)).toEqual([VENUE_NAME])
    await expect(page.getByRole('button', { name: new RegExp(VENUE_NAME) })).toBeVisible()

    await page.getByRole('button', { name: 'Bộ lọc' }).click()
    const districtResponse = page.waitForResponse((response) => isVenueSearch(response, (params) => params.get('district') === 'Hải Châu'))
    await page.getByRole('button', { name: 'Hải Châu', exact: true }).click()
    expect((await districtResponse).ok()).toBeTruthy()

    const priceResponse = page.waitForResponse((response) => isVenueSearch(response, (params) => params.get('maxPricePerHour') === '120000'))
    await page.getByRole('button', { name: 'Đến 120.000đ' }).click()
    expect((await priceResponse).ok()).toBeTruthy()

    const availabilityResponse = page.waitForResponse((response) => isVenueSearch(response, (params) => params.get('availableOnly') === 'true'))
    await page.getByRole('button', { name: /Chỉ hiện sân còn trống/ }).click()
    const availabilityPayload = await (await availabilityResponse).json()
    expect(availabilityPayload.content.some((venue) => venue.id === ctx.venue.id)).toBeTruthy()
    await page.getByRole('button', { name: 'Xem kết quả' }).click()

    const venueCard = page.getByRole('button', { name: new RegExp(VENUE_NAME) })
    await expect(venueCard).toContainText('1 Bạch Đằng')
    await expect(venueCard).toContainText('120.000đ/giờ')
    assertNoErrors()
  })

  test('2.1.14, 2.1.20: dùng vị trí thật của trình duyệt và lọc bán kính trên backend', async ({ page, context }) => {
    await context.grantPermissions(['geolocation'], { origin: 'http://127.0.0.1:5173' })
    await context.setGeolocation({ latitude: 16.0609, longitude: 108.2237 })
    await page.goto('/')

    const nearResponse = page.waitForResponse((response) => isVenueSearch(response, (params) => (
      params.get('lat') === '16.0609'
      && params.get('lng') === '108.2237'
      && params.get('radiusKm') === '5'
    )))
    await page.getByRole('button', { name: 'Gần tôi' }).click()
    const nearPayload = await (await nearResponse).json()
    const venue = nearPayload.content.find((item) => item.id === ctx.venue.id)
    expect(venue).toBeTruthy()
    expect(Number(venue.distanceKm)).toBeLessThan(0.1)
    await expect(page.getByRole('button', { name: new RegExp(VENUE_NAME) })).toContainText(/\(0(?:\.0+)?km\)/)

    await page.getByRole('button', { name: /Bộ lọc/ }).click()
    const distance = page.locator('input[type="range"]')
    const radiusResponse = page.waitForResponse((response) => isVenueSearch(response, (params) => params.get('radiusKm') === '2'))
    await distance.fill('2')
    expect((await radiusResponse).ok()).toBeTruthy()
    await expect(page.getByText('2 km', { exact: true }).first()).toBeVisible()
  })

  test('2.1.15-2.1.18: marker, thông tin nhanh, danh sách và điều hướng từ bản đồ', async ({ page, context }) => {
    await context.grantPermissions(['geolocation'], { origin: 'http://127.0.0.1:5173' })
    await context.setGeolocation({ latitude: 16.0609, longitude: 108.2237 })
    const initialResponse = page.waitForResponse((response) => isVenueSearch(response, (params) => params.get('size') === '100'))
    await page.goto('/map')
    const payload = await (await initialResponse).json()

    await expect(page.locator('.leaflet-venue-pin')).toHaveCount(payload.content.length)
    const namedMarker = page.locator(`.leaflet-venue-pin[aria-label="${VENUE_NAME}"]`)
    await expect(namedMarker).toBeVisible()
    await namedMarker.click()

    await expect(page.getByRole('heading', { name: VENUE_NAME })).toBeVisible()
    await expect(page.getByText('1 Bạch Đằng', { exact: false })).toBeVisible()
    await expect(page.getByText('120.000đ/giờ', { exact: true }).first()).toBeVisible()
    await expect(page.getByText('1 sân', { exact: true })).toBeVisible()
    await expect(page.getByRole('link', { name: 'Xem chi tiết sân' })).toHaveAttribute('href', `/san/${ctx.venue.id}`)

    await page.getByRole('button', { name: 'Mở danh sách sân' }).click()
    await expect(page.getByText(`${payload.content.length} sân phù hợp`)).toBeVisible()
    await expect(page.getByText(VENUE_NAME, { exact: true })).toBeVisible()

    const locatedResponse = page.waitForResponse((response) => isVenueSearch(response, (params) => (
      params.get('lat') === '16.0609' && params.get('lng') === '108.2237'
    )))
    await page.getByRole('button', { name: 'Lấy vị trí của tôi' }).click()
    expect((await locatedResponse).ok()).toBeTruthy()
    await expect(page.getByText('Đã tìm thấy vị trí của bạn')).toBeVisible()

    await namedMarker.click()
    await page.getByRole('link', { name: 'Xem chi tiết sân' }).click()
    await expect(page).toHaveURL(`/san/${ctx.venue.id}`)
    await expect(page.getByRole('heading', { name: VENUE_NAME })).toBeVisible()
  })

  test('2.1.23-2.1.27: chi tiết, ảnh, chỉ đường, lịch trống và tạm tính tới checkout', async ({ page }) => {
    await loginByApi(page, 'an.nguyen@example.com')
    const initialAvailability = page.waitForResponse((response) => response.url().includes(`/api/v1/venues/${ctx.venue.id}/availability`))
    await page.goto(`/san/${ctx.venue.id}`)
    expect((await initialAvailability).ok()).toBeTruthy()

    await expect(page.getByRole('heading', { name: VENUE_NAME })).toBeVisible()
    await expect(page.getByAltText('Toàn cảnh sân E2E').first()).toBeVisible()
    await page.getByRole('button', { name: 'Khu thi đấu E2E' }).first().click()
    await expect(page.getByText('Khu thi đấu E2E · 2/2')).toBeVisible()
    await page.getByRole('button', { name: 'Đóng thư viện ảnh' }).click()

    const directions = page.getByRole('link', { name: 'Mở chỉ đường' })
    await expect(directions).toHaveAttribute('href', /google\.com\/maps\/dir\/\?api=1&destination=16\.0609,108\.2237/)
    await expect(page.locator('.leaflet-pick-pin')).toBeVisible()

    const nextDayResponse = page.waitForResponse((response) => {
      const url = new URL(response.url())
      return url.pathname === `/api/v1/venues/${ctx.venue.id}/availability` && url.searchParams.get('date') !== new Date().toISOString().slice(0, 10)
    })
    await page.locator('#booking button').filter({ hasText: tomorrowLabel() }).click()
    const availability = await (await nextDayResponse).json()
    expect(availability.courts[0].slots.some((slot) => slot.status === 'available')).toBeTruthy()

    const quoteResponse = page.waitForResponse((response) => response.url() === `${API_BASE_URL}/api/v1/bookings/quote` && response.request().method() === 'POST')
    await page.locator('#booking button[title]:not([disabled])').first().click()
    const quote = await (await quoteResponse).json()
    expect(quote.available).toBeTruthy()
    await expect(page.locator('#booking').getByText(`${Number(quote.totalAmount).toLocaleString('vi-VN')}đ`, { exact: true })).toBeVisible()

    await page.getByRole('button', { name: 'Tiếp tục đặt sân' }).click()
    await expect(page).toHaveURL('/booking/checkout')
    await expect(page.getByRole('heading', { name: 'Xác nhận đặt sân' })).toBeVisible()
    await expect(page.getByText(VENUE_NAME, { exact: true })).toBeVisible()
    await expect(page.getByText(`${Number(quote.totalAmount).toLocaleString('vi-VN')}đ`, { exact: true }).first()).toBeVisible()
  })
})
