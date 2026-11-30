import { expect } from '@playwright/test'
import { execFileSync } from 'node:child_process'
import { rmSync } from 'node:fs'
import path from 'node:path'

const API_BASE_URL = 'http://127.0.0.1:8080'
const DEFAULT_PASSWORD = 'Courtly@123'
export const SEED_ADMIN_EMAIL = 'admin@courtly.vn'
const E2E_USERS = "SELECT id FROM users WHERE email LIKE 'e2e-%@example.com'"

export function watchRuntimeErrors(page, { ignoredUrls = [] } = {}) {
  const errors = []
  page.on('pageerror', (error) => errors.push(`pageerror: ${error.message}`))
  page.on('console', (message) => {
    if (message.type() === 'error') {
      const source = message.location().url
      if (ignoredUrls.some((url) => source.includes(url))) return
      errors.push(`console: ${message.text()}${source ? ` (${source})` : ''}`)
    }
  })
  return () => expect(errors, errors.join('\n')).toEqual([])
}

export async function loginByApi(page, emailOrPhone, password = DEFAULT_PASSWORD) {
  const response = await page.request.post(`${API_BASE_URL}/api/v1/auth/login`, {
    data: { emailOrPhone, password },
  })
  expect(response.ok(), await response.text()).toBeTruthy()
  const payload = await response.json()
  const user = {
    id: payload.user.id,
    name: payload.user.fullName,
    email: payload.user.email ?? '',
    phone: payload.user.phone ?? '',
    avatarUrl: payload.user.avatarUrl ?? null,
    status: payload.user.status,
    roles: payload.user.roles ?? [],
    passwordChangeRequired: Boolean(payload.user.passwordChangeRequired),
  }
  await page.addInitScript(({ token, cachedUser }) => {
    window.localStorage.setItem('courtly_access_token', token)
    window.localStorage.setItem('courtly_cached_user', JSON.stringify(cachedUser))
  }, { token: payload.accessToken, cachedUser: user })
  return { token: payload.accessToken, user }
}

export async function loginThroughUi(page, email, { password = DEFAULT_PASSWORD } = {}) {
  await page.goto('/login')
  await page.locator('[name="courtly_login_email"]').fill(email)
  await page.locator('[name="courtly_login_password"]').fill(password)
  await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click()
  await expect(page).toHaveURL('/')
  await expect(page.getByRole('link', { name: /Nguyen Van An|Tran Thi Binh/ })).toBeVisible()
}

/** Chạy SQL trên database local; chỉ dùng để dựng và dọn dữ liệu E2E. */
export function runSql(sql) {
  return execFileSync('psql', ['-h', 'localhost', '-U', 'courtly', '-d', 'courtly', '-v', 'ON_ERROR_STOP=1', '-At', '-c', sql], {
    env: { ...process.env, PGPASSWORD: 'courtly' },
    encoding: 'utf8',
  }).trim()
}

/** Chủ sân mẫu duy nhất của dữ liệu seed. */
export const SEED_OWNER_EMAIL = 'thang.owner@example.com'

/**
 * Tài khoản chủ sân tạm cho E2E (2.3.1), dùng mật khẩu mẫu và bị bắt đổi mật khẩu.
 * Mượn hash mật khẩu của chủ sân seed để không phải tự băm.
 */
export function createTemporaryOwner(email) {
  deleteTemporaryOwner(email)
  runSql(`
    INSERT INTO users (id, full_name, email, password_hash, status, email_verified_at, password_change_required)
    SELECT gen_random_uuid(), 'E2E Chu San Tam', '${email}', password_hash, 'active', now(), true
    FROM users WHERE email = '${SEED_OWNER_EMAIL}';
    INSERT INTO user_roles (user_id, role_id)
    SELECT u.id, r.id FROM users u, roles r WHERE u.email = '${email}' AND r.code = 'owner';
    INSERT INTO court_owner_profiles (user_id, business_name, verification_status)
    SELECT id, 'E2E Ho kinh doanh', 'pending' FROM users WHERE email = '${email}';
  `)
}

export function deleteTemporaryOwner(email) {
  runSql(`
    DELETE FROM audit_logs WHERE actor_id IN (SELECT id FROM users WHERE email = '${email}');
    DELETE FROM users WHERE email = '${email}';
  `)
}

const E2E_VENUES = "SELECT id FROM venues WHERE name LIKE 'E2E %'"

/** Xóa mọi sân E2E (tên bắt đầu bằng "E2E ") cùng booking và nhật ký liên quan. */
export function deleteE2eVenues() {
  // Ảnh tải lên (2.3.6) nằm trên đĩa của backend: xóa thư mục ảnh của từng sân E2E.
  const venueIds = runSql(E2E_VENUES).split('\n').filter(Boolean)
  for (const venueId of venueIds) {
    rmSync(path.resolve(import.meta.dirname, '../../backend/uploads/venues', venueId), { recursive: true, force: true })
  }
  runSql(`
    DELETE FROM booking_commissions WHERE booking_id IN (SELECT id FROM bookings WHERE venue_id IN (${E2E_VENUES}));
    DELETE FROM audit_logs WHERE entity_type IN ('payments', 'commission_payment_reports')
       AND (entity_id IN (SELECT p.id FROM payments p JOIN bookings b ON b.id = p.booking_id WHERE b.venue_id IN (${E2E_VENUES}))
         OR entity_id IN (SELECT id FROM commission_payment_reports WHERE reference_code LIKE 'E2E%'));
    DELETE FROM commission_payment_reports WHERE reference_code LIKE 'E2E%';
    DELETE FROM commission_settlements WHERE note LIKE 'E2E%';
    DELETE FROM booking_disputes WHERE booking_id IN (SELECT id FROM bookings WHERE venue_id IN (${E2E_VENUES}));
    DELETE FROM refunds WHERE booking_id IN (SELECT id FROM bookings WHERE venue_id IN (${E2E_VENUES}));
    DELETE FROM payments WHERE booking_id IN (SELECT id FROM bookings WHERE venue_id IN (${E2E_VENUES}));
    DELETE FROM bookings WHERE venue_id IN (${E2E_VENUES});
    DELETE FROM audit_logs WHERE entity_id IN (${E2E_VENUES})
       OR entity_id IN (SELECT c.id FROM courts c WHERE c.venue_id IN (${E2E_VENUES}))
       OR (new_data ->> 'venueId')::uuid IN (${E2E_VENUES})
       OR (old_data ->> 'venueId')::uuid IN (${E2E_VENUES});
    DELETE FROM venues WHERE name LIKE 'E2E %';
  `)
}

/** Chủ sân tạo một sân E2E qua API (2.3.3); trả về chi tiết sân. */
export async function createE2eVenue(page, token, name, courts = [{ name: 'Sân A', courtCode: 'A', courtType: 'standard', indoor: true }]) {
  const response = await page.request.post(`${API_BASE_URL}/api/v1/owner/venues`, {
    headers: { Authorization: `Bearer ${token}` },
    data: {
      name,
      address: '1 Bạch Đằng',
      district: 'Hải Châu',
      latitude: 16.0609,
      longitude: 108.2237,
      phone: '02363111222',
      services: [],
      courts,
    },
  })
  expect(response.status(), await response.text()).toBe(201)
  return response.json()
}

/**
 * Cho sân E2E nhận đặt được: đã duyệt, mở cửa 05:00–23:00 mỗi ngày, 120.000đ/giờ.
 * Duyệt sân là việc của quản trị viên (2.3.34) nên làm thẳng bằng SQL.
 */
export function makeVenueBookable(venueId) {
  runSql(`
    UPDATE venues SET status = 'active', approval_status = 'approved' WHERE id = '${venueId}';
    INSERT INTO venue_operating_hours (id, venue_id, day_of_week, open_time, close_time, is_closed)
    SELECT gen_random_uuid(), '${venueId}', d, '05:00', '23:00', false FROM generate_series(1, 7) AS d
    ON CONFLICT (venue_id, day_of_week) DO NOTHING;
    INSERT INTO court_price_rules (id, court_id, start_time, end_time, price_per_hour, effective_from)
    SELECT gen_random_uuid(), c.id, '05:00', '23:00', 120000, CURRENT_DATE - 1 FROM courts c
    WHERE c.venue_id = '${venueId}'
      AND NOT EXISTS (SELECT 1 FROM court_price_rules r WHERE r.court_id = c.id);
  `)
}

/**
 * Chủ sân gửi nhiều booking tới sân E2E và chấp nhận chúng; trả về danh sách booking.
 * Mỗi booking 60 phút (120.000đ) ở các giờ đã cho, vào thứ Hai sắp tới.
 */
export async function createAcceptedBookings(page, { ownerToken, playerToken, venue, times }) {
  const monday = nextMondayIso()
  const bookings = []
  for (const time of times) {
    const response = await page.request.post(`${API_BASE_URL}/api/v1/bookings`, {
      headers: { Authorization: `Bearer ${playerToken}` },
      data: { courtId: venue.courts[0].id, startTime: `${monday}T${time}:00+07:00`, durationMinutes: 60, note: 'E2E' },
    })
    expect(response.status(), await response.text()).toBe(201)
    const booking = await response.json()
    const accepted = await page.request.post(`${API_BASE_URL}/api/v1/owner/booking-requests/${booking.id}/accept`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    })
    expect(accepted.status(), await accepted.text()).toBe(200)
    bookings.push(booking)
  }
  return bookings
}

/** Người chơi báo đã trả và chủ sân xác nhận thu tiền cho các booking đã được chấp nhận. */
export async function collectPayments(page, { ownerToken, playerToken, bookings }) {
  for (const booking of bookings) {
    const payment = await (await page.request.get(`${API_BASE_URL}/api/v1/payments/by-booking/${booking.id}`, {
      headers: { Authorization: `Bearer ${playerToken}` },
    })).json()
    const reported = await page.request.post(`${API_BASE_URL}/api/v1/payments/${payment.id}/report-paid`, {
      headers: { Authorization: `Bearer ${playerToken}` }, data: { method: 'cash' },
    })
    expect(reported.status(), await reported.text()).toBe(200)
    const confirmed = await page.request.post(`${API_BASE_URL}/api/v1/payments/${payment.id}/confirm-received`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    })
    expect(confirmed.status(), await confirmed.text()).toBe(200)
  }
}

/** Ngày thứ Hai sắp tới (giờ Việt Nam), dạng YYYY-MM-DD. */
export function nextMondayIso() {
  return runSql("SELECT (date_trunc('week', (now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date) + interval '7 day')::date")
}

export function resetPartnerE2eData() {
  const sql = `
    DELETE FROM player_connections
    WHERE source_request_id IN (
      SELECT id FROM partner_requests WHERE message LIKE 'E2E:%'
    );
    DELETE FROM partner_requests WHERE message LIKE 'E2E:%';
  `
  execFileSync('psql', ['-h', 'localhost', '-U', 'courtly', '-d', 'courtly', '-v', 'ON_ERROR_STOP=1', '-c', sql], {
    env: { ...process.env, PGPASSWORD: 'courtly' },
    stdio: 'ignore',
  })
}

/**
 * Tạo tài khoản E2E (mật khẩu mặc định Courtly@123) bằng SQL; email luôn dạng e2e-*@example.com
 * để deleteE2eUsers dọn được. Trả về id.
 */
export function createE2eUser({ tag, name, role = 'player', status = 'active', phone = null }) {
  const email = `e2e-${tag}@example.com`
  return runSql(`
    WITH u AS (
      INSERT INTO users (full_name, email, phone, password_hash, status, email_verified_at)
      SELECT '${name}', '${email}', ${phone ? `'${phone}'` : 'NULL'}, password_hash, '${status}', now()
      FROM users WHERE email = 'an.nguyen@example.com'
      RETURNING id)
    INSERT INTO user_roles (user_id, role_id)
    SELECT u.id, r.id FROM u, roles r WHERE r.code = '${role}'
    RETURNING user_id`)
}

/** Xóa tài khoản E2E và nhật ký liên quan. */
export function deleteE2eUsers() {
  runSql(`
    DELETE FROM audit_logs WHERE (entity_type = 'users' AND entity_id IN (${E2E_USERS})) OR actor_id IN (${E2E_USERS});
    DELETE FROM users WHERE email LIKE 'e2e-%@example.com';
  `)
}

/** Chụp ảnh để xem giao diện thật; chỉ chạy khi đặt biến môi trường SHOTS_DIR. */
export async function shot(page, name) {
  if (!process.env.SHOTS_DIR) return
  await page.screenshot({ path: `${process.env.SHOTS_DIR}/${name}.png`, fullPage: false })
}

/** Chính sách phí seed (10%). Các spec phí không bao giờ được xóa bản ghi này, kể cả khi đang bị đổi tên. */
export const SEED_FEE_POLICY_ID = 'a62ebf89-b950-3039-bd0e-156a7523a800'

/** Xóa chính sách phí do E2E tạo; luôn giữ chính sách seed. */
export function deleteE2eFeePolicies() {
  runSql(`DELETE FROM platform_fee_configs WHERE name LIKE 'E2E %' AND id <> '${SEED_FEE_POLICY_ID}'`)
}

/**
 * S12: hoa hồng thật của chủ sân mẫu (vd booking mẫu được job tự hoàn thành) làm lệch số nợ mà các E2E công nợ mong đợi.
 * Tạm cất các khoản không thuộc sân E2E sang bảng phụ trong lúc chạy spec, rồi trả lại nguyên trạng.
 * Không có khoá ngoại nào trỏ tới booking_commissions nên cất/trả an toàn; chạy lại nhiều lần vẫn đúng.
 */
export function parkSeedOwnerCommissions() {
  runSql(`
    CREATE TABLE IF NOT EXISTS e2e_parked_commissions (LIKE booking_commissions INCLUDING DEFAULTS);
    WITH moved AS (
      DELETE FROM booking_commissions c USING bookings b, venues v, users u
      WHERE b.id = c.booking_id AND v.id = b.venue_id AND u.id = c.owner_id
        AND u.email = '${SEED_OWNER_EMAIL}' AND v.name NOT LIKE 'E2E %'
      RETURNING c.*)
    INSERT INTO e2e_parked_commissions SELECT * FROM moved;
  `)
}

export function restoreSeedOwnerCommissions() {
  runSql(`
    CREATE TABLE IF NOT EXISTS e2e_parked_commissions (LIKE booking_commissions INCLUDING DEFAULTS);
    INSERT INTO booking_commissions SELECT * FROM e2e_parked_commissions ON CONFLICT DO NOTHING;
    DELETE FROM e2e_parked_commissions;
  `)
}

/**
 * E2E báo cáo đơn đặt sân xử thua nhiều lần trên sân mẫu làm hệ thống tự tạm ngưng sân (đúng nghiệp vụ, ngưỡng 3 lần),
 * nhưng sân mẫu bị ngưng thì các spec sau không còn sân hoạt động để dùng. Bật lại sân mẫu bị ngưng do test.
 */
export function reactivateSeedVenues() {
  runSql(`UPDATE venues SET status = 'active', suspension_reason = NULL, suspended_at = NULL
    WHERE name NOT LIKE 'E2E %' AND approval_status = 'approved' AND status = 'inactive' AND suspension_reason IS NOT NULL`)
}
