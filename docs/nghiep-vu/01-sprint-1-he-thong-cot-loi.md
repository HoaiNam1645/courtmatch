# Sprint 1 — Hệ thống cốt lõi (đặc tả triển khai)

> Đặc tả đủ chi tiết để cài đặt lại từng chức năng: dữ liệu, API, quy tắc kiểm tra, công thức, trạng thái, màn hình, thông báo, tiêu chí kiểm thử.
> Phạm vi: tài khoản, hồ sơ người chơi, tìm sân, lịch trống, đặt sân, người chơi cùng, voucher khi đặt, thanh toán trực tiếp, huỷ và hoàn tiền, tác vụ tự động (mã gốc 2.1.1–2.1.42).
> Bối cảnh chung: [00-tong-quan.md](00-tong-quan.md). Quy ước chung (xác thực, lỗi, phân trang, múi giờ) giống [Sprint 2 §0](02-sprint-2-ghep-cap-thong-minh.md#0-quy-ước-chung). Cập nhật: 03/12/2026.

---

## 0. Quy ước riêng của Sprint 1

| Mục | Quy ước |
|---|---|
| API công khai (không cần đăng nhập) | `POST /api/v1/auth/{register, login, verify-email, verify-email/resend, password-reset, password-reset/verify, password-reset/confirm}`, `POST /api/v1/bookings/quote`, `GET /api/v1/venues/**`, `GET /api/v1/media/**`, `GET /api/v1/vouchers/public`. Mọi API khác cần JWT. |
| Frontend với khách | Không gọi API cần đăng nhập khi chưa có token (chặn ngay ở client theo đúng danh sách trên). Trang cần đăng nhập hiện **lời nhắc đăng nhập theo ngữ cảnh** + thanh điều hướng + link `/login?next=<trang hiện tại>`. |
| Tiền | VNĐ, `numeric(12,2)`, hiển thị không lẻ (`120.000đ`). Giá luôn do máy chủ tính, **không** nhận số tiền từ client. |
| Ngày giờ sân | Giờ mở cửa, khung giờ, bảng giá là giờ địa phương (`time`). Thời điểm đặt (`start_time`, `end_time`) là `timestamptz` quy đổi từ ngày + giờ địa phương VN. |
| Dữ liệu tạm ở trình duyệt | `sessionStorage`: `courtly_pending_booking` (lựa chọn sân/giờ trước bước xác nhận), `courtly_pending_partner` (mảng tối đa 3 `{userId, name}`), `courtly_pending_verification` (email đang chờ xác minh). `localStorage`: `courtly_access_token`, `courtly_cached_user`. |

### 0.1. Enum

| Enum | Giá trị |
|---|---|
| `UserStatus` | `pending` (chưa xác minh email), `active`, `inactive` (tạm ngừng), `banned` (khoá) |
| Vai trò (`roles.code`) | `player`, `owner`, `staff` (chưa dùng), `admin` |
| `Gender` | `male`, `female`, `other` |
| `SkillLevel` | `beginner` (Mới chơi), `intermediate` (Trung bình), `advanced` (Nâng cao), `professional` (Chuyên nghiệp) |
| `DominantHand` | `left`, `right`, `both` |
| `PlayingStyle` | `attacking` (Thiên công), `balanced` (Cân bằng), `defensive` (Phòng thủ) |
| `PlayType` | `single`, `double`, `mixed` |
| `BookingStatus` | `pending_owner_confirmation`, `awaiting_payment`, `confirmed`, `rejected`, `cancelled`, `completed`, `expired`, `disputed`, `refunded` |
| `BookingItemStatus` | `pending`, `confirmed`, `cancelled`, `completed`, `expired` (chỉ `pending`/`confirmed` giữ chỗ) |
| `BookingPartnerStatus` | `invited` (Chờ trả lời), `accepted` (Sẽ chơi cùng), `declined` (Không tham gia) |
| `PaymentStatus` | `awaiting_payment`, `payer_reported`, `confirmed`, `rejected`, `expired`, `disputed`, `partially_refunded`, `refunded`, `cancelled` |
| `PaymentMethod` | `owner_bank_transfer` (chuyển khoản cho chủ sân), `cash` (tiền mặt tại sân) |
| `SlotStatus` | `available`, `booked`, `blocked`, `past` |

---

## 1. Mô hình dữ liệu

```
users(id, full_name NN, email UNIQUE-ci, phone UNIQUE (dạng 0xxxxxxxxx), password_hash (bcrypt), avatar_url,
      email_verified_at, phone_verified_at, status DEFAULT 'pending' CHECK in (active,inactive,banned,pending),
      password_change_required DEFAULT false, last_login_at, created_at, updated_at,
      CHECK (email IS NOT NULL OR phone IS NOT NULL))
roles(id, code UNIQUE, name, description) ; user_roles(user_id, role_id, assigned_at)

email_verification_requests(id, user_id, email, verification_hash (băm mã 6 số), expires_at, verified_at, used_at,
                            attempt_count ≥0, resend_count ≥0, requested_ip, user_agent, created_at)
password_reset_requests(id, user_id, channel email|phone, destination, verification_hash, expires_at, verified_at,
                        used_at, attempt_count, resend_count, requested_ip, user_agent, created_at)

player_profiles(user_id PK, gender, date_of_birth, skill_level, skill_score, dominant_hand, playing_style,
                preferred_play_type, bio ≤240, created_at, updated_at)
player_availability_slots(id, user_id, day_of_week 1..7, start_time, end_time > start_time)
player_preferred_locations(id, user_id, label ≤100, address ≤500, latitude, longitude, location geography(Point,4326),
                           radius_km (1..30), is_default, created_at)

venues(id, owner_id, name, slug UNIQUE, description, address, ward, district, province='Đà Nẵng', country='VN',
       latitude, longitude, location geography, phone, email,
       status pending|active|inactive|rejected, approval_status pending|approved|rejected,
       average_rating 0..5, review_count ≥0, slot_step_minutes 30|60 DEFAULT 60,
       approved_by/at, rejected_by/at, rejection_code, rejection_reason, suspension_reason, suspended_at,
       created_at, updated_at)
courts(id, venue_id, name, court_code UNIQUE(venue_id,court_code), court_type DEFAULT 'standard', surface_type,
       indoor DEFAULT true, status active|inactive|maintenance)
court_price_rules(id, court_id, day_of_week NULL=mọi ngày | 1..7, start_time, end_time>start, price_per_hour ≥0,
                  effective_from DEFAULT today, effective_to NULL|≥from, status active|inactive,
                  EXCLUDE: không chồng lấn (sân con, ngày, khung giờ, khoảng hiệu lực) giữa các quy tắc active)
venue_operating_hours(id, venue_id, day_of_week 1..7 UNIQUE(venue,day), open_time, close_time, is_closed,
                      CHECK(is_closed OR close_time > open_time))
venue_images(id, venue_id, image_url, caption, display_order, is_cover)
services(id, code UNIQUE, name, description) ; venue_services(venue_id, service_id, price NULL=không niêm yết|≥0, note)
court_blocks(id, court_id, start_time tz, end_time tz > start, reason, status active|cancelled, created_by)

bookings(id, booking_code UNIQUE 'CT-YYYYMMDD-NNNN', user_id (người đặt), venue_id, status DEFAULT 'pending_owner_confirmation',
         total_amount ≥0 (giá gốc), discount_amount 0..total (voucher), voucher_id NULL, note ≤500,
         price_locked_at NN, owner_response_expires_at, owner_responded_at, owner_responded_by,
         payment_expires_at, confirmed_at, completed_at, cancelled_at, cancellation_reason,
         rejected_at, rejection_reason, created_at, updated_at)
         -- payable = total_amount − discount_amount
booking_items(id, booking_id, court_id, start_time tz, end_time tz > start, price ≥0, status DEFAULT 'pending',
              EXCLUDE USING gist (court_id =, tstzrange(start,end,'[)') &&) WHERE status IN (pending, confirmed))
              -- chống đặt trùng ở tầng DB
booking_partners(id, booking_id, user_id, position 1..3, status invited|accepted|declined, responded_at, decline_reason ≤300,
                 created_at, UNIQUE(booking_id,user_id), UNIQUE(booking_id,position))
booking_status_history(id, booking_id, old_status, new_status, reason, changed_by NULL=hệ thống, actor_role, created_at)

payments(id, booking_id, recipient_owner_id, amount (= payable), method cash|owner_bank_transfer,
         status DEFAULT 'awaiting_payment', bank_name, bank_account_no, bank_account_name (chụp lại lúc tạo),
         reference_content (mã đơn bỏ ký tự đặc biệt, vd CT202612010001), proof_url, payer_reported_at,
         confirmed_at, confirmed_by, rejected_at, rejected_by, rejection_reason, expired_at, created_at, updated_at)
payment_status_history(id, payment_id, old_status, new_status, reason, changed_by, created_at)

voucher_redemptions(id, voucher_id, user_id, booking_id, original_amount, discount_amount ≤ original,
                    status applied|released, created_at, released_at)
refunds(id, payment_id, booking_id, dispute_id NULL (NULL = hoàn do huỷ), amount >0, reason,
        status requested|approved|awaiting_owner_refund|owner_reported_refunded|confirmed|rejected|failed,
        owner_reported_at, proof_url, owner_note, player_complaint, complained_at, confirmed_by, confirmed_at,
        auto_confirmed, requested_by, approved_by, created_at, updated_at)
```

---

## 2. Tài khoản

### 2.1. Đăng ký — `POST /api/v1/auth/register` → 201

```json
// request
{ "fullName": "Nguyễn Văn An", "email": "an@example.com", "phone": "0901234567",
  "password": "matkhau123", "confirmPassword": "matkhau123" }
// response VerificationSentResponse
{ "email": "an@example.com", "expiresInSeconds": 900, "resendAfterSeconds": 60 }
```

| Trường | Quy tắc | Câu lỗi |
|---|---|---|
| `fullName` | bắt buộc, cắt khoảng trắng, 2–150 | "Vui lòng nhập họ và tên" / "Họ và tên từ 2 đến 150 ký tự" |
| `email` | bắt buộc, định dạng email, ≤255, so trùng không phân biệt hoa thường | "Vui lòng nhập email" / "Email không đúng định dạng" / 409 `EMAIL_ALREADY_EXISTS` "Email này đã được đăng ký." |
| `phone` | tuỳ chọn; chuẩn hoá (`+84…`/`84…` → `0…`, bỏ khoảng trắng); phải là di động VN `0[35789]xxxxxxxx` | "Số điện thoại không hợp lệ." / 409 `PHONE_ALREADY_EXISTS` "Số điện thoại này đã được đăng ký." |
| `password` | 8–72, có ≥1 chữ cái và ≥1 chữ số | "Mật khẩu từ 8 đến 72 ký tự" / "Mật khẩu phải có ít nhất một chữ cái và một chữ số" |
| `confirmPassword` | bằng `password` | "Mật khẩu nhập lại không khớp" |

Xử lý:

- Tạo `users(status=pending)` với vai trò `player` và một `player_profiles` rỗng.
- Tạo `email_verification_requests`: mã 6 chữ số ngẫu nhiên (chỉ lưu bản băm), `expires_at = now + 15'`.
- Gửi email: tiêu đề "{mã} là mã xác minh tài khoản Courtly của bạn".

### 2.2. Xác minh email — `POST /api/v1/auth/verify-email` `{email, code}` → 200 `AuthResponse`

- `code` khớp `^\d{6}$` → "Mã xác minh gồm 6 chữ số".
- Lấy yêu cầu mới nhất chưa dùng của email:
  - Hết hạn hoặc không có → 400 `VERIFICATION_CODE_INVALID` "Mã xác minh không đúng hoặc đã hết hạn. Vui lòng yêu cầu mã mới."
  - Sai → tăng `attempt_count`, báo 400 "Mã xác minh không đúng. Bạn còn {n} lần thử."
  - `attempt_count ≥ 5` → 429 `VERIFICATION_TOO_MANY_ATTEMPTS` "Bạn đã nhập sai quá nhiều lần. Vui lòng yêu cầu mã mới."
- Đúng → `used_at = now`, `users.status = active`, `email_verified_at = now`, cấp JWT.

```json
// AuthResponse
{ "accessToken": "jwt", "tokenType": "Bearer", "expiresIn": 86400,
  "user": { "id","fullName","email","phone","avatarUrl","status":"active","roles":["player"],"passwordChangeRequired":false } }
```

**Gửi lại** — `POST /api/v1/auth/verify-email/resend` `{email}`:

- Cách lần gửi trước ≥ 60 giây; tối đa 5 lần/giờ cho mỗi email.
- Vượt → 429 kèm "Vui lòng đợi {n} giây rồi gửi lại mã." hoặc "Bạn đã yêu cầu gửi mã quá nhiều lần. Vui lòng thử lại sau một giờ."
- Mỗi lần gửi tạo mã mới, mã cũ hết hiệu lực.

**Màn hình `/register` → `/register/verify`**:

- Đăng ký thành công thì lưu `{email, sentAt, resendAfterSeconds}` vào `courtly_pending_verification` rồi chuyển trang.
- Trang xác minh hiện email **đã che** (`n•••@gmail.com`), 6 ô nhập mã (dán được cả chuỗi), đếm ngược nút "Gửi lại mã".
- Thành công → lưu token, về trang chủ.
- Mở trang khi chưa có yêu cầu → thẻ "Chưa có yêu cầu nào" + "Về trang đăng ký" + "Đã có tài khoản? Đăng nhập".

### 2.3. Đăng nhập — `POST /api/v1/auth/login` `{emailOrPhone, password}` → `AuthResponse`

1. Tìm theo email (không phân biệt hoa thường) hoặc số điện thoại đã chuẩn hoá. Không có hoặc sai mật khẩu → 401 `INVALID_CREDENTIALS` "Email, số điện thoại hoặc mật khẩu không đúng." (không phân biệt hai trường hợp).
2. `status=pending` → 403 `EMAIL_NOT_VERIFIED` "Tài khoản chưa xác minh email. Vui lòng nhập mã đã gửi tới email của bạn." Frontend lưu `courtly_pending_verification` và chuyển sang `/register/verify`.
3. `banned`/`inactive` → 403 `ACCOUNT_DISABLED` "Tài khoản {đang bị khóa | đang tạm ngừng}{. Lý do: …}. Nếu bạn cho rằng có nhầm lẫn, hãy liên hệ quản trị viên Courtly." Lý do lấy từ nhật ký thay đổi trạng thái gần nhất.
4. Thành công → `last_login_at = now`, JWT hạn 24 giờ (claim gồm `roles`).

**Màn hình `/login`**:

- Chỉ đăng nhập bằng **email**. Không có tab số điện thoại, không có nút Google.
- Ô email (`name=courtly_login_email`), ô mật khẩu (có nút hiện/ẩn), link "Quên mật khẩu?", link "Đăng ký".
- **Trang đích** sau đăng nhập:
  1. Đọc `?next=`. Chỉ nhận đường dẫn nội bộ (bắt đầu bằng một `/`, không `//`, không `\`, không phải `/login`, `/register`, `/forgot-password`, `/reset-password`).
  2. Mật khẩu tạm (`passwordChangeRequired`) → `/owner/change-password`.
  3. `next` bắt đầu bằng `/admin` → dùng nếu là admin, ngược lại về trang chủ của vai trò.
  4. `next` bắt đầu bằng `/owner` → dùng nếu là chủ sân, ngược lại về trang chủ của vai trò.
  5. Trang người chơi → chỉ dùng cho tài khoản không phải admin hoặc chủ sân.
  6. Trang chủ theo vai trò: admin `/admin`; chủ sân `/owner`; người chơi `/`.

### 2.4. Phiên, đăng xuất, thông tin hiện tại

- `GET /api/v1/auth/me` → `UserResponse`. `POST /api/v1/auth/logout` → 204.
- Frontend xoá token và người dùng đã lưu, về trang chủ.
- API trả 401 → frontend xoá token và phát sự kiện "hết phiên" (giao diện về trạng thái khách).

### 2.5. Quên mật khẩu

| Bước | API | Quy tắc |
|---|---|---|
| Gửi mã (`/forgot-password`) | `POST /api/v1/auth/password-reset` `{channel:"email", destination}` → `{expiresInSeconds:600, resendAfterSeconds:60}` | `channel=phone` → 400 `RESET_CHANNEL_UNSUPPORTED` "Hiện tại chỉ hỗ trợ gửi mã xác minh qua email.". Email không tồn tại vẫn trả 200 (không lộ). Cách 60 giây, tối đa 5 lần/giờ. |
| Xác minh (`/forgot-password/verify`) | `POST …/password-reset/verify` `{destination, code}` → `{resetToken, expiresInSeconds:600}` | Mã 6 số, hạn 10 phút, sai tối đa 5 lần (cùng câu lỗi như xác minh email, mã `RESET_CODE_INVALID` / `RESET_TOO_MANY_ATTEMPTS`). |
| Đặt lại (`/reset-password`) | `POST …/password-reset/confirm` `{resetToken, password, confirmPassword}` → 204 | Token hạn 10 phút, dùng một lần → ngược lại 400 `RESET_TOKEN_INVALID` "Phiên đặt lại mật khẩu không hợp lệ hoặc đã hết hạn. Vui lòng làm lại từ đầu.". Trùng mật khẩu cũ → 400 `PASSWORD_SAME_AS_OLD`. Thành công → `/reset-password/success`. |

### 2.6. Tiêu chí kiểm thử (tài khoản)

- Đăng ký → nhập mã đúng → đăng nhập được. Sai 5 lần → 429; xin mã mới thì mã cũ vô hiệu.
- Email trùng (khác hoa thường) → 409; số điện thoại `+84 90 123 4567` trùng `0901234567` → 409.
- Đăng nhập tài khoản chưa xác minh → chuyển sang màn nhập mã. Tài khoản bị khoá → hiện lý do khoá.
- `/login?next=//evil.com` → về `/`. Chủ sân với `next=/bookings` → `/owner`.

---

## 3. Hồ sơ người chơi

### 3.1. API

**`GET /api/v1/users/me/profile`**:

```json
{ "user": UserResponse,
  "profile": { "gender","dateOfBirth","bio","skillLevel","skillScore","dominantHand","playingStyle","preferredPlayType" },
  "statistics": { "totalMatches":0,"totalWins":0,"totalLosses":0,"winRate":0,"ratingScore":1000,"lastPlayedAt":null },
  "availability": [ {"dayOfWeek":2,"startTime":"18:00","endTime":"21:00"} ],
  "preferredLocations": [ {"id","label","address","latitude","longitude","radiusKm":5,"isDefault":true} ] }
```

Chưa có `player_statistics` → trả số 0 và **`ratingScore = 1000`**, không trả null.

**`PUT /api/v1/users/me/profile`** — thông tin cá nhân:

| Trường | Quy tắc |
|---|---|
| `fullName` | bắt buộc, 2–150 |
| `email`, `phone` | phải có ít nhất một ("Vui lòng nhập email hoặc số điện thoại"); không trùng tài khoản khác → 409 "Email này đã được tài khoản khác sử dụng." / "Số điện thoại này đã được tài khoản khác sử dụng."; số di động VN |
| `gender` | enum hoặc null |
| `dateOfBirth` | ở quá khứ; tuổi ≥ 10 → "Người chơi phải từ 10 tuổi trở lên" |
| `bio` | ≤ 240 |

**`PUT /api/v1/users/me/preferences`** — thiết lập chơi. **Thay thế toàn bộ** danh sách lịch rảnh và khu vực bằng danh sách gửi lên:

| Trường | Quy tắc |
|---|---|
| `skillLevel`, `dominantHand`, `playingStyle`, `preferredPlayType` | enum hoặc null |
| `availability[]` | ≤ 7; mỗi phần tử `dayOfWeek` 1–7, `startTime` < `endTime` ("Giờ kết thúc phải sau giờ bắt đầu"); **mỗi thứ một khung** ("Mỗi thứ trong tuần chỉ được khai báo một khung giờ") |
| `preferredLocations[]` | ≤ 10; `label` bắt buộc ≤100; `address` ≤500; `latitude` −90..90, `longitude` −180..180 (có thể null = chưa ghim); `radiusKm` 1–30; **tối đa một** `isDefault` ("Chỉ được chọn một địa điểm mặc định"). Có toạ độ → lưu thêm `location` (PostGIS). |

### 3.2. Màn hình

**`/profile`**:

| Khu vực | Nội dung |
|---|---|
| Thẻ chính | Ảnh/chữ cái đầu, tên, email, số điện thoại, nút "Chỉnh sửa hồ sơ" |
| Chỉ số | **Điểm kỹ năng Elo** (= `statistics.ratingScore`, người mới 1.000), số trận, tỷ lệ thắng, trận gần nhất |
| Lối tắt | Lịch đặt sân, Trận đấu, Phong độ, **Ưu đãi của tôi** (`/uu-dai`), Thiết lập chơi |
| Khu vực ưu tiên | Từng khu vực: nhãn, địa chỉ, bán kính, "Mặc định"; chưa ghim toạ độ → cảnh báo "Chưa ghim vị trí trên bản đồ, nên không dùng để tìm sân theo bán kính. Bấm Quản lý để ghim." |
| Mức độ hoàn thiện | % = số mục đạt / 11; danh sách **3 mục thiếu đầu tiên** theo thứ tự ưu tiên bên dưới; đủ hết → "Hồ sơ đã đầy đủ. Bạn sẽ được ghép cặp chính xác hơn." |

Thứ tự mục hoàn thiện:

1. Thêm khu vực chơi (cần để tìm đối tác).
2. Ghim vị trí khu vực chơi trên bản đồ (cần để tìm đối tác).
3. Thiết lập lịch rảnh (cần để tìm đối tác).
4. Chọn trình độ.
5. Chọn phong cách chơi.
6. Chọn hình thức chơi.
7. Chọn tay thuận.
8. Chọn giới tính.
9. Bổ sung ngày sinh.
10. Thêm ảnh đại diện.
11. Viết giới thiệu bản thân.

**`/profile/edit`**: form các trường §3.1, kiểm tra phía client giống máy chủ, hiện lỗi máy chủ đúng ô (`fieldErrors`).

**`/profile/preferences`**:

- Thẻ trình độ (4 lựa chọn), tiêu đề phụ "Elo {điểm}".
- Tay thuận, phong cách, hình thức.
- **Lịch rảnh**: 7 dòng theo thứ, bật/tắt, giờ bắt đầu và kết thúc.
- **Khu vực**: thêm, sửa, xoá; bản đồ để ghim; bán kính 1–30; chọn mặc định.
- Nút Lưu gửi toàn bộ.

### 3.3. Tiêu chí kiểm thử

- Người mới: hồ sơ hiện Elo 1.000; 3 mục thiếu đầu là khu vực, ghim vị trí, lịch rảnh.
- Hai khung cùng thứ → 400; hai khu vực mặc định → 400; bán kính 0 hoặc 31 → 400.
- Sinh năm cách đây 9 tuổi → 400.

---

## 4. Tìm sân

### 4.1. Tìm kiếm — `GET /api/v1/venues` (công khai)

| Query | Quy tắc |
|---|---|
| `q` | ≤150; khớp tên sân, quận hoặc địa chỉ **không phân biệt dấu và hoa thường** (`unaccent`, LIKE `%q%`) |
| `district` | ≤100; khớp đúng tên quận |
| `lat`, `lng` | phải đi cặp ("Phải gửi cả lat và lng, hoặc không gửi trường nào") |
| `radiusKm` | 0,1–50 (mặc định 5), chỉ áp dụng khi có `lat/lng` |
| `maxPricePerHour` | ≥0; sân có giá thấp nhất ≤ giá này |
| `minRating` | 0–5 |
| `availableOnly` | true → chỉ sân còn khung trống hôm nay |
| `page`, `size` | mặc định 0, 20 (≤100) |

**Luôn lọc**:

- Sân `status=active` ∧ `approval_status=approved`.
- Sân bị tạm ngưng (`inactive` do báo cáo) không hiện.
- Chủ sân bị **hạn chế mức 2** do nợ quá hạn → sân bị ẩn.

**Sắp xếp**: khoảng cách tăng dần (khi có toạ độ) → điểm đánh giá giảm dần → tên.

**Dòng kết quả `VenueSummaryResponse`**:

```json
{ "id","slug","name","district","address","phone","latitude","longitude","coverImageUrl",
  "averageRating":4.5,"reviewCount":2,"courtCount":3,"minPricePerHour":110000,"maxPricePerHour":150000,
  "todayOpenTime":"05:00","todayCloseTime":"22:00","closedToday":false,"distanceKm":2.4 }
```

- `courtCount` = số sân con `active`.
- `today*` lấy theo thứ hiện tại giờ VN.
- `averageRating`/`reviewCount` chỉ tính đánh giá đang hiển thị.

**`GET /api/v1/venues/districts`** → `[ {"district":"Hải Châu","venueCount":2} ]` (chỉ quận có sân hiển thị). Giao diện không khai báo cứng danh sách quận.

### 4.2. Màn hình tìm sân (`/`, Khám phá, `/ban-do`)

- **Ô tìm kiếm**: "Tìm tên sân, quận hoặc địa chỉ".
- **Lọc nhanh**:

| Chip | Tác dụng |
|---|---|
| Gần tôi | `radiusKm = 5` + vị trí hiện tại |
| Còn sân hôm nay | `availableOnly = true` |
| Đánh giá cao | `minRating = 4` |
| Giá tốt | `maxPricePerHour = 120000` |

- **Hộp "Bộ lọc sân"**: quận (hoặc tất cả); khoảng cách 2–15 km; giá tối đa 100.000 / 120.000 / 150.000 / không giới hạn; "Chỉ hiện sân còn trống". Nút "Xóa từ khóa và bộ lọc".
- **Thẻ sân**: ảnh bìa, tên, quận, điểm (**"Mới" khi `reviewCount = 0`**), giá từ, giờ mở cửa hôm nay ("Hôm nay nghỉ"), khoảng cách.
- **Trống**: "Không tìm thấy sân phù hợp."
- **Bản đồ** (Leaflet + OpenStreetMap):
  - Nút "Lấy vị trí của tôi" (trạng thái: đang định vị / đã cho phép / bị từ chối / trình duyệt không hỗ trợ; bị từ chối thì vẫn xem toàn thành phố).
  - Marker theo toạ độ, tooltip tên + giá.
  - Bấm marker → bảng xem nhanh (điểm, khoảng cách, giá, giờ) + "Xem chi tiết sân" (`/san/{slug}`) + "Chọn lịch đặt sân" (`/san/{slug}#booking`).
  - Danh sách bên cạnh dùng cùng bộ lọc.
- **Trang chủ**: phần "Gần bạn và còn lịch đẹp", dải ưu đãi lấy voucher thật (`GET /api/v1/vouchers/public`), lối tắt. Khám phá là danh sách đầy đủ có bộ lọc.

### 4.3. Chi tiết sân — `GET /api/v1/venues/{slugOrId}` (công khai)

```json
{ "id","slug","name","description","address","ward","district","province","latitude","longitude","phone","email",
  "averageRating","reviewCount","minPricePerHour","maxPricePerHour",
  "images":[{"id","imageUrl","caption","displayOrder","cover"}],                   // sắp: ảnh bìa trước, rồi displayOrder
  "services":[{"code","name","description","price","note"}],                     // price null = không niêm yết, 0 = miễn phí
  "operatingHours":[{"dayOfWeek":1,"openTime":"05:00","closeTime":"22:00","closed":false}],   // đủ 7 ngày
  "courts":[{"id","name","courtCode","courtType","surfaceType","indoor",
             "priceRules":[{"dayOfWeek":null,"startTime":"05:00","endTime":"17:00","pricePerHour":110000}]}] }
```

- Chỉ sân hiển thị được; ngược lại 404 "Không tìm thấy sân này."
- `courts` gồm sân con `active`; `priceRules` gồm quy tắc `active` có hiệu lực hôm nay.
- Frontend tự tính **số sân** = `courts.length` và **giờ hôm nay** từ `operatingHours` theo thứ hiện tại (giờ VN).

**Màn hình `/san/{slug}`**:

| Khu vực | Nội dung |
|---|---|
| Ảnh lớn | Huy hiệu điểm góc trên trái ("{điểm} ({n} đánh giá)" hoặc "Chưa có đánh giá"), nút ảnh trước/sau + "i / n" góc **trên phải** (không đè địa chỉ), quận, tên, địa chỉ |
| Thư viện | Ảnh nhỏ chọn được, xem toàn màn hình |
| Thẻ nhanh | Giờ mở cửa hôm nay, "{n} sân", khoảng giá |
| Vị trí | Bản đồ nhúng, "Mở chỉ đường" (Google Maps theo toạ độ) |
| Sân con & bảng giá | Từng sân con: trong nhà/ngoài trời, mặt sân, mã, bảng giá theo khung |
| Tiện ích, Giờ mở cửa 7 ngày, Đánh giá | Đánh giá: điểm trung bình, phân bố sao, danh sách (Sprint 3) |
| Đặt lịch nhanh (`#booking`) | §5 |

Trang hiển thị đầy đủ ở màn 390px, không tràn ngang.

---

## 5. Lịch trống và chọn giờ

### 5.1. `GET /api/v1/venues/{venueId}/availability?date=YYYY-MM-DD&durationMinutes=60` (công khai)

| Kiểm tra | Lỗi |
|---|---|
| Sân hiển thị được | 404 "Không tìm thấy sân này." |
| `date ≥ hôm nay` (giờ VN) | 400 "Không xem được lịch của ngày đã qua." |
| `date ≤ hôm nay + 60 ngày` | 400 "Chỉ xem được lịch trong vòng 60 ngày tới." |
| `durationMinutes ∈ {60, 90, 120}` | 400 "Chỉ nhận 60, 90 hoặc 120 phút" |

```json
{ "venueId","date","closed":false,"openTime":"05:00","closeTime":"22:00","durationMinutes":60,
  "courts":[ { "courtId","courtName","courtCode","availableCount":12,
               "slots":[ {"startTime":"05:00","endTime":"06:00","startAt","endAt","status":"available","totalPrice":110000} ] } ] }
```

**Thuật toán sinh khung** cho mỗi sân con `active`:

```
Ngày nghỉ (is_closed) → closed=true, slots rỗng.
start = open_time; lặp khi start + duration ≤ close_time; start += venues.slot_step_minutes (30 hoặc 60):
  khung = [start, start + duration)
  status =
    past       nếu startAt ≤ now + 15 phút
    blocked    nếu giao với court_blocks active của sân con
    booked     nếu giao với booking_items status ∈ {pending, confirmed}
    available  ngược lại
  totalPrice = giá theo §5.2 (null nếu thiếu bảng giá cho một phần khung → không đặt được)
```

### 5.2. Báo giá — `POST /api/v1/bookings/quote` `{courtId, startTime, durationMinutes}` (công khai)

**Kiểm tra**:

- Sân con tồn tại → 404 "Không tìm thấy sân con này.". Sân con `active` → 404 "Sân con này đang tạm ngừng nhận đặt sân.". Sân hiển thị được.
- `startTime` ở tương lai; `durationMinutes ∈ {60,90,120}` → "Thời lượng không hợp lệ."

**Kết quả**:

```json
{ "venueId","venueName","courtId","courtName","date","startTime","endTime","startTimeOfDay":"17:30","endTimeOfDay":"18:30",
  "durationMinutes":60,"totalAmount":125000,"available":true,"unavailableReason":null,
  "segments":[ {"startTime":"17:30","endTime":"18:00","pricePerHour":110000,"amount":55000},
               {"startTime":"18:00","endTime":"18:30","pricePerHour":140000,"amount":70000} ] }
```

**Tính giá theo đoạn**:

```
Quy tắc áp dụng = các court_price_rules active của sân con, effective_from ≤ ngày ≤ effective_to (hoặc null),
                  day_of_week = thứ của ngày hoặc null (mọi ngày).
cursor = giờ bắt đầu; lặp khi cursor < giờ kết thúc:
   rule = quy tắc có start_time ≤ cursor < end_time   (không có → thiếu giá)
   đoạn = [cursor, min(rule.end_time, giờ kết thúc)]
   amount = round(price_per_hour × số_phút / 60, 0, HALF_UP)
   cursor = cuối đoạn
totalAmount = Σ amount
```

**`available = false`** kèm `unavailableReason`:

| Lý do | Câu |
|---|---|
| Ngoài giờ mở cửa | "Khung giờ nằm ngoài giờ mở cửa." |
| Qua nửa đêm | "Khung giờ vượt quá nửa đêm, vui lòng chọn giờ khác." |
| Ngày nghỉ | "Sân nghỉ vào ngày này." |
| Bị khoá | "Sân đang bị khóa trong khung giờ này." |
| Đã có người đặt | "Khung giờ này vừa có người đặt." |
| Thiếu giá | "Khung giờ này chưa có giá." |

### 5.3. Khu "Đặt lịch nhanh" trên trang sân

- Chọn **sân con** (danh sách sân con), **ngày** (dải 7 ngày tới, cuộn ngang được), **thời lượng** 60/90/120.
- Lưới giờ: còn trống / đã đặt / tạm khoá (khung `past` mờ, không chọn được).
- Chọn khung → gọi báo giá → hiện ngày, khung giờ, **tạm tính**. Đổi ngày/sân con/thời lượng thì xoá lựa chọn và giá cũ.
- Nút **"Tiếp tục đặt sân"** (khoá khi chưa chọn hoặc báo giá `available=false`): lưu vào `courtly_pending_booking`:

  ```json
  { "venueId","venueName","courtId","courtName","date","startTime","endTime","startAt","endAt","durationMinutes","price" }
  ```

  rồi chuyển `/booking/checkout`.
- Nút "Gọi sân" (`tel:`).
- Đang có người chơi cùng tạm chọn → banner "Bạn đang đặt sân để chơi cùng {n} người" + danh sách (bỏ từng người) + "Thêm người (đánh đôi cần 3)" nếu < 3.

---

## 6. Đặt sân

### 6.1. Máy trạng thái booking

```
pending_owner_confirmation ──chấp nhận──▶ awaiting_payment ──chủ sân xác nhận thu tiền──▶ confirmed ──hết giờ chơi──▶ completed
        │                                   │  (hoặc người chơi chọn tiền mặt: giữ chỗ)          │
        ├─ chủ sân từ chối ──▶ rejected      ├─ quá 30' chưa báo trả, chưa chọn tiền mặt ─▶ expired
        ├─ quá hạn duyệt ────▶ expired       │                                                    │
        └─ người đặt huỷ ────▶ cancelled ◀───┴────────────── người đặt huỷ (theo chính sách) ◀──┘
confirmed/completed ── báo cáo đơn (Sprint 3) ──▶ disputed ──▶ (kết luận) … refunded
```

Mỗi lần đổi trạng thái → ghi `booking_status_history(old, new, reason, changed_by|NULL=hệ thống)`. Trạng thái `booking_items`:

| Booking | Booking items |
|---|---|
| Tạo | `pending` |
| `confirmed` | `confirmed` |
| `completed` | `completed` |
| `rejected` / `cancelled` | `cancelled` |
| `expired` | `expired` (giải phóng khung) |

### 6.2. Tạo yêu cầu — `POST /api/v1/bookings` → 201 `BookingDetailResponse`

```json
{ "courtId":"uuid","startTime":"2026-12-07T23:00:00Z","durationMinutes":60,"note":"Nhờ chuẩn bị 2 ống cầu",
  "voucherCode":"CHAOBAN10","partnerUserIds":["uuid","uuid","uuid"] }   // partnerUserId (1 người) vẫn nhận để tương thích
```

**Xử lý (một giao dịch)**:

1. Báo giá như §5.2. Không `available` → 409 `BOOKING_SLOT_TAKEN` "Khung giờ này vừa có người đặt. Vui lòng chọn giờ khác." (hoặc lý do tương ứng). Thiếu giá → 400 "Khung giờ này chưa có bảng giá."
2. Chủ sân đang bị **hạn chế mức 1** do nợ quá hạn → 409 "Sân tạm thời không nhận đặt sân mới."
3. **Hạn duyệt** `owner_response_expires_at` (§7.1). Không tính được (quá sát giờ) → 409 `BOOKING_TOO_SOON` "Khung giờ này quá gần, chủ sân không kịp duyệt. Vui lòng chọn giờ khác hoặc gọi sân."
4. **Người chơi cùng**: gộp `partnerUserId` + `partnerUserIds`, bỏ trùng, giữ thứ tự.
   - > 3 → 400 "Mời tối đa 3 người chơi cùng."
   - Mỗi người phải khác người đặt, đang `active`, có vai trò player → 400 "Người chơi cùng không hợp lệ." (`fieldErrors.partnerUserId`: "Chỉ chọn được người chơi khác đang hoạt động").
5. **Voucher** (nếu có, không phân biệt hoa thường):

| Kiểm tra | Câu lỗi (409 `VOUCHER_INVALID`) |
|---|---|
| Tồn tại | "Mã voucher không tồn tại." |
| `active`, trong khoảng hiệu lực | "Voucher không còn hiệu lực." |
| Còn lượt (`total_limit`) | "Voucher đã hết lượt sử dụng." |
| Người này chưa dùng (redemption `applied`) | "Bạn đã dùng voucher này rồi." |
| Đủ điều kiện (Elo, số trận có booking, số tuần hoạt động) | "Bạn chưa đủ điều kiện dùng voucher này." |

   - `discount = min(round2(total × percent / 100), max_discount_amount, total)`.
   - Ghi `voucher_redemptions(applied)`.
6. Sinh `booking_code = CT-{yyyyMMdd giờ VN}-{số thứ tự trong ngày, 4 chữ số}`; trùng thì thử số kế tiếp.
7. Tạo `bookings` (`status = pending_owner_confirmation`, `total_amount`, `discount_amount`, `price_locked_at = now`), `booking_items(pending, price)`, `booking_partners(invited, position 1..n)`.
   - Ràng buộc chống trùng ở DB vi phạm (đặt đồng thời) → 409 `BOOKING_SLOT_TAKEN`.
8. Ghi lịch sử: "Đã gửi yêu cầu cho chủ sân".

**Thông báo**:

| Người nhận | Loại | Tiêu đề / nội dung |
|---|---|---|
| Chủ sân | `booking_request` (bắt buộc) | "Yêu cầu đặt sân mới" — "{người đặt} đặt {sân}, {sân con} lúc {giờ}. Mã {mã}. Chơi cùng {B, C}. Có dùng voucher {mã}, Courtly bù phần giảm. Hạn duyệt: {hạn}." |
| Mỗi người chơi cùng | `booking_partner` | "Bạn được mời chơi cùng" — "{A} đặt {sân}, {sân con} lúc {giờ} và mời bạn chơi cùng (cùng {những người khác}). Tiền sân {payable}, chia đều {n} người mỗi người {⌈payable/n⌉} ({A} thanh toán cho chủ sân, mọi người tự chia với nhau). Đang chờ chủ sân duyệt. Hãy cho {A} biết bạn có tham gia không." (`n` = 1 + số người chơi cùng chưa từ chối) |

**Màn hình `/booking/checkout`** (cần đăng nhập; khách → lời nhắc "Đăng nhập để đặt sân", đăng nhập xong quay lại đúng bước):

- Đọc `courtly_pending_booking`; không có → về trang chủ.
- Hiện: sân, sân con, ngày, khung giờ, thời lượng, giá tạm tính, người đặt, banner người chơi cùng, **khu voucher**, ô ghi chú (≤500), ô "Tôi đồng ý điều khoản đặt sân" (bắt buộc).
- **Khu voucher**:
  - Danh sách voucher đang phát hành (`GET /api/v1/vouchers`): voucher dùng được có nút "Dùng"; chưa đủ điều kiện thì mờ, ghi "Chưa đủ điều kiện" + điều kiện còn thiếu ("Cần Elo 1.300 (bạn có 1.000)"); đã dùng thì ghi "Bạn đã dùng".
  - Ô nhập mã + "Áp dụng" (lỗi hiện dưới ô).
  - Áp dụng xong: "Giảm {x} · Courtly chịu phần giảm này" + tổng mới, nút "Bỏ".
  - Link "Xem tất cả ưu đãi và điều kiện" (`/uu-dai`).
  - Không có voucher: "Hiện chưa có voucher nào đang phát hành. Ưu đãi mới sẽ được báo qua chuông thông báo."
- **"Gửi yêu cầu đặt sân"** → thành công: xoá `courtly_pending_booking` và `courtly_pending_partner`, chuyển `/bookings/{id}`. Lỗi → hiện câu máy chủ, giữ nguyên lựa chọn.

### 6.3. Chi tiết — `GET /api/v1/bookings/{id}`

Xem được nếu là **người đặt**, hoặc **người chơi cùng chưa declined**. Ngược lại 404 "Không tìm thấy đơn đặt sân."

```json
{ "id","bookingCode","status","totalAmount":120000,"discountAmount":12000,"payableAmount":108000,"voucherCode",
  "note","expiresAt" /* hạn hiện hành: hạn duyệt khi chờ duyệt, hạn thanh toán khi chờ thanh toán */,
  "confirmedAt","cancelledAt","cancellationReason","createdAt","cancellable",
  "venue":{"id","slug","name","address","phone","coverImageUrl","latitude","longitude"},
  "items":[{"id","courtId","courtName","startTime","endTime","price","status"}],
  "statusHistory":[{"oldStatus","newStatus","reason","bySystem","createdAt"}],
  "partners":[{"id","fullName","status":"invited|accepted|declined","respondedAt","declineReason"}],
  "canReportIssue","reportDeadline","canRequestRefund","dispute":{...}|null,
  "cancellation":{"cancellable","reason","paid","paidAmount","refundPercent","refundAmount","fullRefundUntil","cancelUntil"}|null,
  "viewerRole":"booker|partner","bookerName" }
```

Với `viewerRole = partner`:

- `cancellable = false`; `cancellation`, `canReportIssue`, `canRequestRefund` không có.
- **Không** gọi API thanh toán.

**Màn hình `/bookings/{id}`**:

| Khu vực | Hiển thị |
|---|---|
| Đầu trang | Mã đơn, "Tạo lúc …", nhãn trạng thái |
| Tiến trình | Từng mốc `statusHistory` (tiêu đề theo trạng thái, lý do, thời điểm) |
| Thông tin sân | Ảnh, tên, địa chỉ, sân con, ngày giờ, "Chỉ đường", "Gọi sân" |
| Chi tiết chi phí | Tiền sân, "Voucher {mã} −{giảm}", **Tổng cộng** (= payable), dòng "Courtly chịu phần giảm của voucher" |
| Chờ chủ sân duyệt | "Chủ sân đang kiểm tra lịch…" + **"Hạn chủ sân phản hồi: {hạn}. Quá hạn, yêu cầu tự hủy và bạn sẽ được báo."** |
| Chờ thanh toán (người đặt) | "Chuyển khoản cho chủ sân trước {hạn}, hoặc chọn trả tiền mặt tại sân để giữ chỗ." + nút **"Xem hướng dẫn thanh toán"** (→ `/payments/{paymentId}`). Đã chọn tiền mặt → "Bạn đã chọn trả tiền mặt tại sân; chỗ được giữ tới giờ chơi." |
| **Chơi cùng** | §6.4 |
| Huỷ (người đặt, `cancellable`) | Khung "Bạn cần thay đổi kế hoạch?" + chính sách (§8) + nút "Hủy đặt sân". Không huỷ được → câu lý do. |
| Đã huỷ có hoàn tiền | Khung hoàn tiền: số được hoàn, tiến độ (chờ chủ sân hoàn → chủ sân báo đã hoàn kèm chứng từ → bạn xác nhận/khiếu nại) |
| Đã hoàn thành | "Ghi kết quả trận với {những người chơi cùng}" (→ `/matches/new?booking=`), "Đánh giá sân" (Sprint 3) |

Trang **tự tải lại ngầm** khi quay lại tab và mỗi 30 giây.

### 6.4. Người chơi cùng

**Trả lời** — `POST /api/v1/bookings/{id}/partner-response` `{join: bool, reason ≤300}` → `BookingDetailResponse`:

- Chỉ người chơi cùng chưa declined của booking → ngược lại 404.
- Booking `∈ {pending_owner_confirmation, awaiting_payment, confirmed}` và **chưa tới giờ chơi** → ngược lại 409 `BOOKING_REVIEW_INVALID` "Booking này không còn nhận trả lời."
- Cùng trạng thái hiện tại → trả về, không đổi, không thông báo.
- Đổi trạng thái → `status = accepted | declined`, `responded_at = now`, `decline_reason` (chỉ khi declined).
- Thông báo người đặt: "Đối tác sẽ chơi cùng bạn" hoặc "Đối tác không tham gia" (kèm lý do; "Booking của bạn vẫn giữ nguyên").
- `accepted` vẫn đổi sang `declined` được tới trước giờ chơi.

**Khu "Chơi cùng" trên chi tiết booking**:

- **Người đặt**: tiêu đề "Chơi cùng {n} người"; mỗi người một dòng: tên + nhãn trạng thái ("Chờ trả lời" vàng / "Sẽ chơi cùng" xanh / "Không tham gia" xám) + "Đang chờ trả lời." hoặc "Không tham gia: {lý do}".
- **Người được mời**: tiêu đề "{A} mời bạn chơi cùng"; nhãn trạng thái của chính mình; "Cùng chơi: {những người khác chưa từ chối}".
  - Đang `invited`: nút **"Tham gia"** / **"Không tham gia"**. Đang `accepted`: nút "Không tham gia nữa".
  - Chọn không tham gia → ô lý do (tuỳ chọn) + "Xác nhận không tham gia" (thành công → về `/bookings`).
- **Chia tiền** (khi còn người tham gia và booking chưa huỷ): "Tiền sân phải trả {payable}", "Chia đều {1 + số người chưa từ chối} người, mỗi người {⌈payable / n⌉}", ghi chú ai thanh toán cho chủ sân và "mọi người tự chuyển cho nhau; Courtly không thu hộ".
- Trước giờ chơi: "Sau khi chơi xong, mọi người có thể ghi kết quả trận cùng nhau (trận đôi đủ 4 người)".

**Thông báo tới người chơi cùng chưa từ chối** (cùng nội dung chính như người đặt):

- Chủ sân nhận / từ chối booking.
- Chủ sân xác nhận thu tiền (booking đã chốt).
- Người đặt huỷ.
- Booking hết hạn.
- Nhắc lịch.
- Buổi chơi xong (chỉ người `accepted`).

### 6.5. Lịch đặt sân — `GET /api/v1/bookings?tab=all|upcoming|pending|completed|cancelled&q&page&size`

| Tab | Trạng thái |
|---|---|
| `upcoming` (Sắp tới) | `confirmed` |
| `pending` (Chờ xử lý) | `pending_owner_confirmation`, `awaiting_payment` |
| `completed` (Đã hoàn thành) | `completed` |
| `cancelled` (Đã hủy) | `rejected`, `cancelled`, `expired`, `refunded` |
| `all` | mọi trạng thái |

- Gồm booking mình đặt **và** booking mình được mời (chưa declined).
- `q` tìm theo mã đơn hoặc tên sân (không dấu). Sắp xếp mới nhất trước. Tab khác → 400 "Tab không hợp lệ.".
- Dòng `BookingSummaryResponse`: `id, bookingCode, status, totalAmount, venueId/Slug/Name/Address/CoverImageUrl, courtName, startTime, endTime, expiresAt, createdAt, review, canReview, reviewDeadline, viewerRole, bookerName, partners[{id,fullName,status}]`.

**Màn hình `/bookings`**: 4 tab (Sắp tới, Chờ xử lý, Đã hoàn thành, Đã hủy), ô tìm, thẻ booking. Booking được mời có nhãn "Được {A} mời chơi cùng · {trạng thái của mình}"; booking có người chơi cùng ghi "Chơi cùng B (Sẽ chơi cùng), C (Chờ trả lời)". Danh sách tự cập nhật ngầm.

---

## 7. Chủ sân duyệt (phần người chơi nhìn thấy)

> Màn hình và API của chủ sân thuộc Sprint 3; ở đây chỉ quy định kết quả.

### 7.1. Hạn duyệt

```
REVIEW_WINDOW = 30 phút, BEFORE_START = 15 phút
cutoff = giờ chơi − 15'
Đếm 30 phút chỉ trong giờ mở cửa của sân, bắt đầu từ lúc tạo:
  cursor = now; còn = 30'
  lặp theo ngày (giờ VN): nếu ngày nghỉ → sang 00:00 ngày sau
     khoảng mở = [max(cursor, open), close]; nếu cursor ≥ close → sang ngày sau
     dùng = min(còn, close − max(cursor, open)); còn −= dùng; cursor = max(cursor, open) + dùng
  hạn = cursor
hạn = min(hạn, cutoff); nếu hạn ≤ now → không đặt được (BOOKING_TOO_SOON)
```

Ví dụ: sân mở 05:00–23:00, đặt lúc 22:50 cho 08:00 hôm sau → 10' hôm nay + 20' từ 05:00 → hạn 05:20.

### 7.2. Kết quả duyệt

| Hành động | Điều kiện | Kết quả |
|---|---|---|
| Chấp nhận | Booking `pending_owner_confirmation` ∧ chưa quá hạn duyệt | Booking `awaiting_payment`, `payment_expires_at = now + 30'`; tạo `payments(awaiting_payment, method=owner_bank_transfer, amount=payable, thông tin ngân hàng chủ sân chụp lại, reference_content=mã đơn không ký tự đặc biệt)`. Thông báo người đặt "Chủ sân đã chấp nhận đặt sân" ("Chuyển khoản cho chủ sân trong 30 phút, hoặc chọn trả tiền mặt tại sân để giữ chỗ."), người chơi cùng "Chủ sân đã nhận booking bạn được mời". |
| Từ chối `{reasonCode, note}` | như trên | Booking `rejected`, `rejection_reason = "{nhãn lý do}: {ghi chú}"`. Items `cancelled`, voucher `released`. Thông báo người đặt và người chơi cùng. |

Lý do từ chối: Sân đang bảo trì hoặc sửa chữa · Đã có lịch khác đã thoả thuận trước · Khung giờ này sân không thể phục vụ · Sân đang phục vụ sự kiện hoặc giải đấu · Lý do khác (bắt buộc ghi chú ≥ 3 ký tự).

Quá hạn duyệt → 409 "Yêu cầu đã quá hạn phản hồi."; đã xử lý → 409 "Booking không còn chờ chủ sân duyệt."

---

## 8. Thanh toán trực tiếp cho chủ sân

### 8.1. Máy trạng thái thanh toán

```
awaiting_payment ──người chơi báo đã chuyển──▶ payer_reported ──chủ sân xác nhận──▶ confirmed
      │   └─ người chơi chọn tiền mặt (method=cash, vẫn awaiting_payment, booking giữ chỗ) ──chủ sân xác nhận──▶ confirmed
      │                                     payer_reported ──chủ sân "chưa nhận được tiền"──▶ rejected
      ├─ quá 30' chưa báo/chưa chọn tiền mặt ──▶ expired (booking expired)
      └─ booking bị huỷ trước khi trả ──▶ cancelled
confirmed ──huỷ có hoàn / kết luận báo cáo──▶ partially_refunded | refunded ;  báo cáo đơn ──▶ disputed
```

Mỗi lần đổi → `payment_status_history`.

### 8.2. API

**`GET /api/v1/payments/{id}`** · **`GET /api/v1/payments/by-booking/{bookingId}`** (chỉ người đặt; người khác → 404):

```json
{ "id","bookingId","bookingCode","method":"owner_bank_transfer","amount":108000,"status":"awaiting_payment",
  "bankName","bankAccountNo","bankAccountName","referenceContent":"CT202612010001","proofUrl",
  "payerReportedAt","confirmedAt","rejectionReason","expiredAt","secondsRemaining":1500,"createdAt","updatedAt" }
```

Booking chưa được duyệt → 404 "Đơn này chưa có hướng dẫn thanh toán."

| API | Ai | Điều kiện | Kết quả | Lỗi (409 `PAYMENT_STATUS_INVALID` nếu không ghi khác) |
|---|---|---|---|---|
| `POST /payments/{id}/report-paid` `{method: cash\|owner_bank_transfer, proofUrl ≤1000}` | Người đặt | `awaiting_payment` ∧ chưa quá hạn | `payer_reported`, `payer_reported_at=now`; thông báo chủ sân "Người chơi báo đã thanh toán" | "Giao dịch không ở trạng thái có thể báo đã thanh toán." / "Giao dịch đã quá hạn thanh toán." |
| `POST /payments/{id}/pay-at-venue` | Người đặt | Booking `awaiting_payment`, payment `awaiting_payment` | `method=cash`; **giữ chỗ tới giờ chơi** (không bị hết hạn 30'); thông báo chủ sân "Khách sẽ trả tiền mặt tại sân" | "Chỉ chọn trả tiền mặt được khi booking đang chờ thanh toán." |
| `POST /payments/{id}/confirm-received` | Chủ sân của sân | `payer_reported` **hoặc** giữ chỗ tiền mặt | Payment `confirmed`, booking `confirmed`, items `confirmed`; thông báo người đặt "Chủ sân đã xác nhận thu tiền" (+ người chơi cùng) | "Chỉ xác nhận được khi người chơi đã báo thanh toán hoặc chọn trả tiền mặt tại sân." / "Giao dịch đã quá hạn; cần xử lý thủ công nếu tiền đến muộn." |
| `POST /payments/{id}/reject-report` `{reason ≤1000, bắt buộc}` | Chủ sân | `payer_reported` | `rejected` + lý do; thông báo người đặt "Chủ sân chưa nhận được tiền" | "Chỉ từ chối được báo cáo thanh toán đang chờ xác nhận." |

### 8.3. Màn hình `/payments/{id}` (người đặt)

| Trạng thái | Hiển thị |
|---|---|
| `awaiting_payment` (chuyển khoản) | Số tiền phải trả, ngân hàng, số tài khoản, chủ tài khoản, **nội dung chuyển khoản** (mã đơn), nút sao chép từng dòng; **đếm ngược** hạn; nút **"Tôi đã chuyển khoản"** (hộp xác nhận, ô link ảnh chứng từ tuỳ chọn) và **"Trả tiền mặt tại sân"** |
| Giữ chỗ tiền mặt | "Bạn sẽ trả {số tiền} tiền mặt cho chủ sân khi tới chơi. Chỗ được giữ tới giờ chơi." + vẫn có nút "Tôi đã chuyển khoản" nếu đổi ý |
| `payer_reported` | "Đã báo thanh toán lúc …, chờ chủ sân xác nhận." |
| `confirmed` | Chuyển sang `/booking/success/{bookingId}`: mã đơn, sân, ngày giờ, tổng tiền, phương thức, link chi tiết |
| `rejected` | Lý do của chủ sân + gợi ý kiểm tra lại hoặc báo cáo đơn |
| `expired` | "Đã hết hạn thanh toán" + lối đặt lại |

Trang thăm dò trạng thái định kỳ khi đang chờ; tự chuyển khi chủ sân xác nhận.

---

## 9. Huỷ đặt sân và hoàn tiền

### 9.1. Chính sách (`CancellationPolicy`)

```
FULL_REFUND_HOURS = 24, MIN_HOURS_BEFORE_START = 2   (cấu hình)
Kiểm tra theo thứ tự (dừng ở điều kiện đầu tiên không đạt):
1. booking ∉ {pending_owner_confirmation, awaiting_payment, confirmed}
      → không huỷ được: "Đơn này đã được hủy trước đó." (nếu cancelled) / "Đơn này không còn hủy được."
2. now > giờ chơi − 2h (áp dụng cho MỌI đơn, kể cả chưa trả tiền)
      → "Chỉ hủy được trước giờ chơi ít nhất 2 giờ. Vui lòng liên hệ chủ sân."
3. payment.status = payer_reported
      → "Chủ sân đang kiểm tra khoản bạn đã chuyển. Hãy chờ chủ sân xác nhận rồi hủy để được hoàn tiền đúng."
paid = payment.status = confirmed (đã thu tiền)
Nếu !paid: huỷ được, không có khoản hoàn.
Nếu paid:
   now ≤ giờ chơi − 24h → hoàn 100%
   ngược lại            → hoàn 50%, làm tròn xuống tới 1.000đ: floor(floor(paidAmount / 2) / 1000) × 1000
cancellation = { cancellable, reason (nếu không huỷ được), paid, paidAmount, refundPercent, refundAmount,
                 fullRefundUntil = giờ chơi − 24h, cancelUntil = giờ chơi − 2h }
```

### 9.2. `POST /api/v1/bookings/{id}/cancel` `{reason}` (bắt buộc, ≤255) → `BookingDetailResponse`

Chỉ người đặt (người chơi cùng → 404). Kiểm tra theo chính sách. Kết quả:

1. Booking `cancelled`, `cancelled_at`, `cancellation_reason`; items `cancelled`; voucher redemption `released` (dùng lại được).
2. Thanh toán:
   - Chưa thu → payment `cancelled`.
   - Đã thu → tạo `refunds(dispute_id=NULL, amount=refundAmount, status=awaiting_owner_refund, reason="Người chơi huỷ trước giờ chơi, hoàn {p}%")`; payment `refunded` hoặc `partially_refunded`; hoa hồng của booking giảm tương ứng (Sprint 3).
3. Thông báo:
   - Chủ sân: "Người chơi đã hủy đặt sân" (đã trả → "Người chơi hủy đặt sân, cần hoàn tiền" kèm số tiền, liên kết `/owner/bookings?booking={id}`).
   - Người chơi cùng: booking bị huỷ.

**`GET /api/v1/bookings/{id}/refund`** → khoản hoàn của booking (204 nếu không có). Luồng hoàn trực tiếp (chủ sân báo đã hoàn kèm chứng từ → người chơi xác nhận/khiếu nại → tự xác nhận sau 7 ngày) dùng chung với báo cáo đơn (Sprint 3).

**Màn hình**: hộp huỷ hiện trước "Bạn sẽ được hoàn {x} ({p}% số đã trả). Chủ sân hoàn trực tiếp cho bạn; bạn xác nhận khi nhận được tiền.", chọn lý do (danh sách + "Khác"), xác nhận.

---

## 10. Tác vụ tự động

| Tác vụ | Chu kỳ | Điều kiện | Hành động |
|---|---|---|---|
| Hết hạn duyệt | 60 giây | `pending_owner_confirmation` ∧ `owner_response_expires_at ≤ now` | Booking `expired`, items `expired`, voucher `released`. Thông báo người đặt, người chơi cùng, **chủ sân**. |
| Nhắc chủ sân sắp hết hạn duyệt | 60 giây | Yêu cầu sắp hết hạn | Một lần cho mỗi yêu cầu |
| Hết hạn thanh toán | 60 giây | `awaiting_payment` ∧ `payment_expires_at ≤ now` ∧ **không** giữ chỗ tiền mặt ∧ chưa báo trả | Payment và booking `expired`, giải phóng khung, trả voucher. Thông báo người đặt (+ người chơi cùng). |
| Hoàn thành | 60 giây | Booking `confirmed`, hoặc `awaiting_payment` giữ chỗ tiền mặt / đã báo trả, ∧ giờ kết thúc ≤ now | Booking `completed`, items `completed`, `completed_at`; ghi nhận **hoa hồng** (hạn 7 ngày); chưa xác nhận thu tiền → nhắc chủ sân. Thông báo "Buổi chơi đã xong" cho người đặt (ghi kết quả trận + đánh giá sân trước hạn 7 ngày) và người chơi cùng `accepted` (ghi kết quả trận). |
| Nhắc lịch chơi | Định kỳ | Booking `confirmed` (hoặc giữ chỗ tiền mặt), mốc **24 giờ** trước (gửi trong cửa sổ tới 2 giờ trước) và **2 giờ** trước | `booking_reminder` "Nhắc lịch chơi sắp tới" cho người đặt và người chơi cùng chưa declined; **mỗi mốc một lần** mỗi người |

Mọi tác vụ chỉ xử lý bản ghi còn đúng điều kiện (tránh xử lý lặp khi chạy đồng thời) và ghi lịch sử trạng thái với `changed_by = NULL`.

---

## 11. Thông báo của Sprint 1 (tổng hợp)

| Loại | Sự kiện | Người nhận |
|---|---|---|
| `booking_request` (bắt buộc) | Yêu cầu mới; yêu cầu sắp hết hạn; yêu cầu tự hết hạn | Chủ sân |
| `booking_partner` | Được mời chơi cùng; người chơi cùng trả lời | Người chơi cùng / người đặt |
| `booking_confirmed` | Chủ sân chấp nhận, từ chối; xác nhận thu tiền | Người đặt, người chơi cùng |
| `payment_status` | Người chơi báo đã trả / chọn tiền mặt; chủ sân chưa nhận được tiền | Chủ sân / người đặt |
| `booking_cancelled` | Người đặt huỷ; booking hết hạn | Chủ sân, người đặt, người chơi cùng |
| `booking_reminder` | Nhắc 24h, 2h trước giờ chơi; nhắc chủ sân xác nhận thu tiền | Người đặt, người chơi cùng / chủ sân |
| `booking_completed` | Buổi chơi xong | Người đặt, người chơi cùng đã tham gia |

---

## 12. Tiêu chí kiểm thử tổng hợp (đặt sân, thanh toán)

- Hai người đặt cùng một khung cùng lúc → chỉ một thành công, người kia 409 `BOOKING_SLOT_TAKEN`.
- Khung còn < 15 phút → lưới hiện `past`, đặt → 409.
- Đặt lúc gần đóng cửa → hạn duyệt kéo sang giờ mở cửa hôm sau; hạn không vượt giờ chơi − 15'.
- Booking vượt hai khung giá → `totalAmount` = tổng từng đoạn; thiếu giá một đoạn → không đặt được.
- Voucher 10% trần 30.000 trên 120.000 → giảm 12.000; dùng lại lần 2 → 409; huỷ booking → dùng lại được.
- Mời 4 người → 400; mời chính mình → 400; mời trùng → gộp còn 1.
- Người chơi cùng từ chối → không còn xem được booking (404), không nhận thông báo sau đó, tiền chia lại.
- Chủ sân chấp nhận → 30' không báo trả → `expired`; chọn tiền mặt → không hết hạn, giữ tới giờ chơi.
- Huỷ đã trả: 30 giờ trước → hoàn 100%; 10 giờ trước với 125.000 → hoàn 62.000; 1 giờ trước → không huỷ được (kể cả đơn chưa trả); đang chờ chủ sân xác nhận chuyển khoản → không huỷ được.
- Người chơi cùng gọi huỷ hoặc xem thanh toán → 404.
- Hết giờ chơi → `completed` + hoa hồng; người đặt nhận gợi ý ghi trận và đánh giá sân.
- Khách mở `/booking/checkout` → lời nhắc "Đăng nhập để đặt sân", không gọi API cần đăng nhập (không có 401 trên mạng).
- Mọi màn ở 390px không tràn ngang.
