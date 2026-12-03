# Sprint 3 — Quản lý, thông báo và tối ưu (đặc tả triển khai)

> Đặc tả đủ chi tiết để cài đặt lại từng chức năng: dữ liệu, API, quy tắc kiểm tra, công thức, trạng thái, màn hình, thông báo, tiêu chí kiểm thử.
> Phạm vi: chủ sân (hồ sơ, sân, sân con, giá, giờ, ảnh, khoá giờ, duyệt yêu cầu, thu tiền, doanh thu), tài chính hoa hồng, quản trị (tài khoản, vai trò, quyền, chủ sân, duyệt sân, phí, đối soát, voucher, thống kê), đánh giá sân, báo cáo đơn và hoàn tiền, báo cáo vi phạm, ghép đội đôi, phân tích ghép cặp, thông báo (mã gốc 2.3.x).
> Bối cảnh chung: [00-tong-quan.md](00-tong-quan.md). Quy ước chung giống [Sprint 2 §0](02-sprint-2-ghep-cap-thong-minh.md#0-quy-ước-chung); phần đặt sân, thanh toán, huỷ xem [Sprint 1](01-sprint-1-he-thong-cot-loi.md). Cập nhật: 03/12/2026.

---

## 0. Quy ước riêng của Sprint 3

| Mục | Quy ước |
|---|---|
| Tiền tố API | Chủ sân: `/api/v1/owner/**` (vai trò `owner`). Quản trị: `/api/v1/admin/**` (vai trò `admin` + quyền chi tiết). Người chơi: như Sprint 1. |
| Chặn truy cập chủ sân | Mọi API `/owner/**`: không phải chủ sân → 403 "Bạn không có quyền truy cập trang quản lý sân."; tài khoản bị khoá → 403 "Tài khoản đang bị khóa."; `passwordChangeRequired = true` → 403 "Bạn cần đổi mật khẩu tạm trước khi sử dụng trang quản lý sân." (trừ API đổi mật khẩu). |
| Chặn truy cập quản trị | Không phải admin → 403 "Bạn không có quyền truy cập trang quản trị."; thiếu quyền chi tiết → 403 "Bạn chưa được cấp quyền thực hiện thao tác này.". Frontend ẩn mục menu và nút khi thiếu quyền. |
| Dữ liệu thuộc sở hữu | Chủ sân gọi tài nguyên (sân, sân con, booking, báo cáo, đánh giá) không thuộc sân của mình → 404. |
| Nhật ký kiểm toán | Mọi thao tác của chủ sân và quản trị trên dữ liệu nghiệp vụ, tài chính ghi `audit_logs(actor_id NULL=hệ thống, action, entity_type, entity_id, old_data jsonb, new_data jsonb, created_at)`. |
| Không xoá cứng | Quy tắc giá, sân con, khoá giờ, voucher, chính sách phí: đổi trạng thái. Ngoại lệ: ảnh sân, ảnh bằng chứng trước khi gửi, đánh giá sân do chính người viết xoá. |
| Tệp tải lên | Ảnh JPEG, PNG hoặc WebP, ≤ 5 MB mỗi ảnh (sai → "Chỉ nhận ảnh JPEG, PNG hoặc WebP."). Ảnh bằng chứng chỉ người liên quan và quản trị viên tải được. |
| Một chủ sân | Hệ thống có **đúng một** tài khoản chủ sân (do quản trị viên tạo). Chủ sân có thể có nhiều sân. |
| Tự cập nhật | Màn chủ sân (yêu cầu, thanh toán, lịch, báo cáo) và màn quản trị có hàng chờ tự tải lại ngầm khi quay lại tab và mỗi 30 giây. |

### 0.1. Enum

| Enum | Giá trị |
|---|---|
| `VenueStatus` / `ApprovalStatus` | `pending`, `active`, `inactive`, `rejected` / `pending`, `approved`, `rejected` |
| `CourtStatus` | `active`, `maintenance`, `inactive` |
| `CourtType` | `standard` (Tiêu chuẩn), `vip` (VIP) |
| `SurfaceType` | `vinyl` (Thảm PVC), `wood` (Sàn gỗ), `concrete` (Sàn bê tông) |
| Quận/huyện | Hải Châu, Thanh Khê, Sơn Trà, Ngũ Hành Sơn, Liên Chiểu, Cẩm Lệ, Hòa Vang |
| `OwnerVerificationStatus` | `pending`, `verified`, `rejected` |
| `FeeType` | `percentage`, `fixed` |
| `CommissionStatus` | `pending`, `due` (chưa thu), `adjusted` (đã điều chỉnh, chưa thu), `settled` (đã thu), `waived` (miễn do hoàn toàn bộ), `suspended` (tạm hoãn do báo cáo đơn) |
| `SettlementStatus` | `open`, `pending_review` (chủ sân đã gửi thanh toán), `partial`, `paid`, `overdue`, `disputed` |
| `CommissionPaymentReportStatus` | `pending_review`, `confirmed`, `rejected` |
| `DisputeStatus` | `awaiting_owner_response`, `reviewing` (chờ quản trị viên), `resolved`, `rejected`, `cancelled` |
| `DisputeResolution` | `refund_full`, `refund_half`, `owner_no_response` (tự xử, không hoàn), `rejected` |
| `DisputeCategory` | `venue_closed` (Sân đóng cửa), `venue_mismatch` (Sân khác mô tả), `owner_cancelled` (Chủ sân tự hủy), `extra_charge` (Bị thu thêm tiền), `other` (Lý do khác) |
| `RefundStatus` | `awaiting_owner_refund`, `owner_reported_refunded`, `confirmed` (+ `requested`, `approved`, `rejected`, `failed` dự phòng) |
| `ReportStatus` | `pending`, `reviewing`, `resolved`, `rejected` |
| `VenueReviewStatus` | `visible`, `hidden` |
| `DoubleTeamType` | `mens` (đôi nam), `womens` (đôi nữ), `mixed` (đôi nam nữ) |
| `VoucherState` (tính ra) | `active`, `locked`, `scheduled` (chưa tới ngày), `expired`, `exhausted` (hết lượt) |

### 0.2. Quyền chi tiết

| Mã quyền | Ý nghĩa | Mặc định có ở |
|---|---|---|
| `user.manage` | Quản lý tài khoản, khoá/mở người chơi (**quyền cốt lõi**, không gỡ khỏi admin) | admin |
| `user.role.assign` | Gán/gỡ vai trò, sửa ma trận quyền (**quyền cốt lõi**) | admin |
| `owner.verify` | Tạo, sửa, khoá tài khoản chủ sân; xác minh hồ sơ; cấp lại mật khẩu | admin |
| `venue.approve`, `venue.reject` | Duyệt, từ chối sân; bật lại sân bị tạm ngưng | admin |
| `finance.fee.config` | Chính sách phí, ngưỡng hạn chế công nợ | admin |
| `finance.commission.view` / `finance.commission.manage` | Xem / xử lý hoa hồng, kỳ đối soát, thanh toán công nợ, điều chỉnh, ghi nhận hoàn | admin |
| `refund.process` | Xử lý báo cáo đơn đặt sân, xác nhận hoàn tiền thay người chơi | admin |
| `report.handle` | Xử lý báo cáo người chơi, báo cáo đánh giá đối tác, báo cáo đánh giá sân | admin |
| `voucher.manage` | Tạo, sửa, khoá, mở voucher | admin |
| `matching.view` / `matching.manage` | Xem phân tích ghép cặp / nhập, kích hoạt, quay lại model AI | admin |
| `stats.system.view` | Thống kê hệ thống | admin |

Chủ sân có: `venue.create`, `venue.update`, `court.manage`, `court.block`, `booking.review`, `payment.view`, `finance.commission.view`. Người chơi: `booking.create`, `booking.cancel`, `booking.view_own`, `match.record`, `partner.match`, `payment.view`.

---

## 1. Mô hình dữ liệu (bổ sung so với Sprint 1, 2)

```
court_owner_profiles(user_id PK, business_name, tax_code, identity_number, bank_name, bank_account_no, bank_account_name,
                     verification_status pending|verified|rejected, verified_at, verified_by, verification_note,
                     commission_credit ≥0 (số dư trả trước), restriction_level 0|1|2, created_at, updated_at)

audit_logs(id, actor_id NULL, action, entity_type, entity_id, old_data jsonb, new_data jsonb, created_at)
permissions(id, code UNIQUE, name, description) ; role_permissions(role_id, permission_id)

platform_fee_configs(id, name, fee_type percentage|fixed, fee_value, status active|inactive, effective_from, effective_to,
                     created_by, created_at)                -- đúng một bản ghi active
debt_restriction_levels(level 1|2 PK, enabled, min_overdue_amount NULL, min_overdue_days NULL, updated_by, updated_at)

booking_commissions(id, booking_id UNIQUE, owner_id, fee_config_id, fee_type, fee_value (chụp lại), gross_amount (= total_amount),
                    commission_amount, voucher_discount, courtly_owed, courtly_owed_cleared_at,
                    status pending|due|adjusted|settled|waived|suspended, status_before, suspended_at, suspended_dispute_id,
                    settlement_id NULL, calculated_at, due_at (= calculated_at + 7 ngày), settled_at)
commission_settlements(id, owner_id, period_from, period_to, commission_total, adjustment_total, amount_due, amount_paid,
                       status open|pending_review|partial|paid|overdue|disputed, note, payment_reference, proof_url,
                       reviewed_by, reviewed_at, paid_at, created_by, created_at, UNIQUE(owner_id, period_from, period_to))
commission_payment_reports(id, owner_id, settlement_id NULL, amount, courtly_offset_amount, paid_on, reference_code UNIQUE,
                           proof_url, note, status pending_review|confirmed|rejected, review_note, reviewed_by, reviewed_at,
                           recorded_by NULL (admin ghi thay), created_at)

vouchers(id, code UNIQUE [A-Z0-9_-]{3,40}, name, description, discount_percent (0,100], max_discount_amount NULL,
         valid_from, valid_until > valid_from, total_limit NULL, min_elo NULL, min_booking_matches NULL, min_active_weeks NULL,
         status active|locked, created_by, created_at)

venue_reviews(id, booking_id UNIQUE, venue_id, user_id, rating 1..5, comment ≤1000, status visible|hidden,
              owner_reply ≤1000, owner_replied_at, created_at, updated_at)
venue_review_reports(id, review_id, reporter_id (chủ sân), reason, description, status pending|reviewing|resolved|rejected,
                     handled_by, handled_at, handling_action review_hidden|review_kept, handling_note, created_at)
user_reports(id, reporter_id, target_type user|partner_review, target_id, reason, description ≤1000,
             status, handled_by, handled_at, handling_action, handling_note, created_at)

booking_disputes(id, booking_id, reporter_id, category, description ≤2000, refund_requested, requested_refund_amount,
                 status, resolution, resolution_note, owner_response (10–2000), owner_responded_at,
                 owner_response_deadline (= created_at + 48h), owner_reminded_at, reporter_updates_json (≤10 lần bổ sung),
                 handled_by, handled_at, created_at)
dispute_evidences(id, dispute_id, supplement_id NULL, uploaded_by, role player|owner, file_path, original_name, size, content_type, created_at)
refunds(...)                                             -- xem Sprint 1 §1

notifications(id, user_id, type, title, body, link, data jsonb, read_at, created_at)
notification_preferences(user_id, type, in_app_enabled, email_enabled)   -- không có bản ghi = bật cả hai
notification_reminders(user_id, type, entity_id, slot_key, UNIQUE(...))   -- chống gửi nhắc trùng

double_team_suggestions(id, batch_id, requester_id, match_type, player_ids, rank_no, recommended, team1/2 ids,
                        team1_strength, team2_strength, balance_score, team1_win_probability, scoring_source ai|baseline,
                        model_id, detail_json, created_at)
matching_runs(id, kind partner_search|double_team, user_id, duration_ms, result_count, scoring_source, failed, params jsonb, created_at)
```

---

## 2. Chủ sân — tài khoản và hồ sơ

### 2.1. Đăng nhập lần đầu, đổi mật khẩu

- Quản trị viên tạo tài khoản (§9.4) với **mật khẩu tạm** và `password_change_required = true`. Đăng nhập xong frontend chuyển `/owner/change-password` và không cho vào trang khác.
- `POST /api/v1/owner/account/password` `{currentPassword, newPassword, confirmPassword}` → `UserResponse`.

| Kiểm tra | Câu lỗi |
|---|---|
| `newPassword` 8–72, có chữ và số | "Mật khẩu từ 8 đến 72 ký tự" / "Mật khẩu phải có ít nhất một chữ cái và một chữ số" |
| Nhập lại khớp | "Mật khẩu nhập lại không khớp" |
| Mật khẩu hiện tại đúng | 400 "Mật khẩu hiện tại không đúng." |
| Mật khẩu mới khác mật khẩu hiện tại | 400 "Mật khẩu mới phải khác mật khẩu hiện tại." |

Thành công → `password_change_required = false`, chuyển `/owner`.

### 2.2. Hồ sơ doanh nghiệp — `GET/PUT /api/v1/owner/profile`

- Trường: `fullName`, `phone` (di động VN: "Số điện thoại di động Việt Nam gồm 10 số, bắt đầu bằng 03, 05, 07, 08 hoặc 09"; trùng → 409 "Số điện thoại này đã được tài khoản khác sử dụng."), `businessName`, `taxCode`, `identityNumber`, `bankName`, `bankAccountNo`, `bankAccountName`.
- Email đăng nhập chỉ quản trị viên đổi (§9.4).
- **Tài khoản ngân hàng** được chụp lại vào mỗi `payments` lúc chủ sân chấp nhận booking; đổi tài khoản không ảnh hưởng hướng dẫn thanh toán đã tạo.
- Màn `/owner/profile`: thông tin tài khoản, doanh nghiệp, nhận tiền, trạng thái xác minh (Chờ xác minh / Đã xác minh / Bị từ chối + lý do).

---

## 3. Chủ sân — sân, sân con, giờ, giá, ảnh

### 3.1. Tạo sân — `POST /api/v1/owner/venues` → 201 `OwnerVenueDetailResponse`

```json
{ "name":"Sân Cầu Lông Hải Châu","description":"…","address":"12 Lê Duẩn","ward":"Hải Châu 1","district":"Hải Châu",
  "latitude":16.0678,"longitude":108.2208,"phone":"0236 3888 999","email":"san@example.com",
  "services":[{"serviceCode":"parking","price":null,"note":"Gửi xe miễn phí"}],
  "courts":[{"name":"Sân 1","courtCode":"S1","courtType":"standard","surfaceType":"vinyl","indoor":true}] }
```

| Trường | Quy tắc | Câu lỗi |
|---|---|---|
| `name` | bắt buộc, 3–200 | "Tên sân từ 3 đến 200 ký tự" |
| `description` | ≤ 2000 | "Mô tả tối đa 2000 ký tự" |
| `address` | bắt buộc, ≤ 300 | "Vui lòng nhập địa chỉ" |
| `ward` | ≤ 100 | |
| `district` | một trong 7 quận/huyện | "Hệ thống chỉ phục vụ các quận/huyện của Đà Nẵng" |
| `latitude`, `longitude` | bắt buộc; 15,90 ≤ lat ≤ 16,25; 107,80 ≤ lng ≤ 108,35 | "Vui lòng chọn vị trí sân trên bản đồ" / "Vị trí sân phải nằm trong thành phố Đà Nẵng" |
| `phone` | bắt buộc; di động 10 số hoặc cố định 11 số | "Số điện thoại di động 10 số hoặc số cố định 11 số (vd 0236 3xxx xxx)" |
| `email` | email, ≤ 255 | |
| `services[]` | ≤ 20; mã có trong danh mục `services`; không trùng; `price` null (không niêm yết) hoặc ≥ 0 | "Tiện ích không có trong danh mục" / "Tiện ích này đã được chọn" |
| `courts[]` | 1–30 sân con; `courtCode` `^[A-Za-z0-9_-]{1,20}$`, không trùng trong sân; `courtType`, `surfaceType` theo enum | "Sân phải có ít nhất một sân con" / "Mã sân con đã tồn tại trong sân này" / "Loại sân không hợp lệ." |

Lỗi tổng hợp: 400 "Thông tin sân chưa hợp lệ, vui lòng kiểm tra lại." kèm `fieldErrors` (khoá dạng `courts[0].courtCode`).

**Xử lý**:

1. `slug` = tên bỏ dấu, chữ thường, nối bằng `-`, ≤ 200; trùng thì thêm hậu tố số.
2. `province = 'Đà Nẵng'`, `location` = Point(lng, lat).
3. `status = pending`, `approval_status = pending`, `slot_step_minutes = 60`.
4. Sân con `active`.
5. Thông báo `venue_approval` tới quản trị viên có quyền `venue.approve`: "Sân mới chờ duyệt".

Sân mới **chưa hiển thị** cho người chơi tới khi được duyệt (§9.5).

### 3.2. Sửa sân, sân con, gửi duyệt lại

| API | Quy tắc |
|---|---|
| `PUT /owner/venues/{id}` | Cùng kiểm tra như tạo (không gồm `courts`). Sân đã duyệt sửa xong **vẫn hiển thị**, không phải duyệt lại. |
| `POST /owner/venues/{id}/courts` | Thêm sân con; tối đa 30 → 409 "Mỗi sân có tối đa 30 sân con."; trùng mã → 409 "Mã sân con đã tồn tại trong sân này." |
| `PUT /owner/venues/{id}/courts/{courtId}` | `{name ≤100, courtCode, courtType, surfaceType, indoor, status active\|maintenance\|inactive}`. Chuyển khỏi `active` khi sân con còn booking `pending`/`confirmed` chưa chơi → 409 "Hãy xử lý các booking này trước khi tạm ngừng sân con." (kèm danh sách mã booking). |
| `POST /owner/venues/{id}/resubmit` | Chỉ sân `approval_status = rejected` → `pending` (ngược lại 409 "Chỉ gửi duyệt lại được sân đã bị từ chối."). Thông báo quản trị viên. |
| `GET /owner/venues?status&page&size` | Danh sách sân của chủ sân: tên, quận, trạng thái duyệt, số sân con, ảnh bìa. |
| `GET /owner/venue-options` | Danh mục cho form: quận/huyện, loại sân, mặt sân, tiện ích. |

### 3.3. Giờ mở cửa — `GET/PUT /api/v1/owner/venues/{id}/operating-hours`

- Gửi **đủ 7 ngày** (`days[]`, mỗi ngày `{dayOfWeek, closed, openTime, closeTime}`) → "Phải khai báo đủ 7 ngày trong tuần".
- Ngày trùng → "Ngày này bị khai báo hai lần". Ngày mở: bắt buộc giờ mở, giờ đóng, `closeTime > openTime` → "Giờ đóng cửa phải sau giờ mở cửa".
- Lưu thay thế toàn bộ. Booking đã tạo không bị ảnh hưởng.

### 3.4. Bước khung giờ — `GET/PUT /api/v1/owner/venues/{id}/slot-config` `{stepMinutes}`

- Chỉ nhận 30 hoặc 60 → 400 "Bước khung giờ không hợp lệ." (`fieldErrors.stepMinutes`: "Chỉ nhận 30 hoặc 60 phút").
- Quyết định khung giờ bắt đầu hiển thị cho người chơi (Sprint 1 §5.1).

### 3.5. Bảng giá

| API | Mô tả |
|---|---|
| `GET /owner/venues/{id}/price-rules` | Mọi sân con kèm quy tắc (cả đã ngừng, để xem lịch sử) |
| `POST /owner/venues/{id}/courts/{courtId}/price-rules` | Tạo `{dayOfWeek null\|1..7, startTime, endTime, pricePerHour ≥0, effectiveFrom?, effectiveTo?}` |
| `PUT …/price-rules/{ruleId}` | Sửa quy tắc **đang áp dụng** (đã ngừng → 409 "Quy tắc giá này đã ngừng áp dụng, không sửa được nữa.") |
| `DELETE …/price-rules/{ruleId}` | **Ngừng áp dụng** (`status = inactive`), không xoá. Đã ngừng → 409 "Quy tắc giá này đã ngừng áp dụng trước đó." |

**Kiểm tra** (lỗi tổng hợp "Quy tắc giá chưa hợp lệ, vui lòng kiểm tra lại."):

- `endTime > startTime` → "Giờ kết thúc phải sau giờ bắt đầu".
- `effectiveFrom` mặc định hôm nay; không được trước hôm nay (trừ khi giữ nguyên giá trị cũ khi sửa) → "Ngày áp dụng phải từ hôm nay trở đi".
- `effectiveTo` null hoặc ≥ `effectiveFrom` → "Ngày hết áp dụng phải sau hoặc bằng ngày bắt đầu".
- **Không chồng lấn** với quy tắc active khác của cùng sân con khi giao nhau đồng thời về ngày trong tuần (null giao với mọi ngày), khung giờ, khoảng hiệu lực → 409 "Khung giờ này chồng lấn với {mô tả quy tắc}. Hãy sửa hoặc ngừng quy tắc đó trước." (`fieldErrors.startTime`). DB có thêm ràng buộc EXCLUDE.

Giá booking đã tạo không đổi theo bảng giá (`price_locked_at`).

### 3.6. Ảnh sân — `/api/v1/owner/venues/{id}/images`

| API | Quy tắc |
|---|---|
| `POST` (multipart `file`, `caption?`) | ≤ 20 ảnh mỗi sân ("Mỗi sân có tối đa 20 ảnh."), ≤ 5 MB, JPEG/PNG/WebP; file rỗng → "File ảnh rỗng.". Ảnh đầu tiên tự thành ảnh bìa. |
| `PATCH /{imageId}` `{caption}` | Sửa chú thích |
| `POST /{imageId}/cover` | Đặt làm ảnh bìa (bỏ bìa ảnh khác) |
| `PUT /order` `{imageIds[]}` | Phải gồm **đủ mọi ảnh**, không trùng → "Danh sách ảnh không khớp với ảnh hiện có của sân. Vui lòng tải lại trang." |
| `DELETE /{imageId}` | Xoá ảnh và tệp; xoá ảnh bìa thì ảnh đầu tiên còn lại thành bìa |

Ảnh phục vụ công khai qua `GET /api/v1/media/venues/{venueId}/{file}`.

### 3.7. Màn hình `/owner/venues`, `/owner/venues/new`, `/owner/venues/{id}`

- **Danh sách**: thẻ sân + nhãn duyệt (Chờ duyệt / Đang hoạt động / Bị từ chối + lý do / Tạm ngưng + lý do), nút "Thêm sân".
- **Tạo sân**: form thông tin, bản đồ để ghim vị trí (chỉ trong Đà Nẵng), tiện ích, danh sách sân con (thêm/xoá dòng).
- **Chi tiết sân** gồm các tab: Thông tin · Sân con · Bảng giá · Giờ mở cửa · Ảnh · Khoá giờ.
  - Bị từ chối: khung đỏ lý do + nút "Gửi duyệt lại".
  - Bảng giá: theo từng sân con, cột ngày, khung giờ, giá, hiệu lực, trạng thái; nút Sửa / Ngừng áp dụng.
  - Ảnh: kéo thả sắp xếp, đặt bìa, sửa chú thích.

---

## 4. Chủ sân — lịch, khoá giờ, yêu cầu đặt sân, thanh toán

### 4.1. Lịch sân — `GET /api/v1/owner/venues/{id}/schedule?date=YYYY-MM-DD&days=1`

- Trả từng sân con và các khối trong ngày: booking (mã, người đặt, trạng thái, giờ), khoá giờ (lý do), giờ mở cửa.
- Màn `/owner` (lịch): chọn sân, ngày; lưới sân con × giờ; bấm booking mở chi tiết; nút "Khoá giờ".

### 4.2. Khoá giờ — `/api/v1/owner/venues/{id}/blocks`

`POST` `{courtIds[1..30], startTime, endTime, reason 3–255}` → danh sách khoảng khoá tạo được.

| Kiểm tra | Câu lỗi |
|---|---|
| Sân con thuộc sân, không trùng | "Có sân con không thuộc sân này." / "Sân con bị chọn trùng." |
| `endTime > startTime` | "Thời điểm kết thúc phải sau thời điểm bắt đầu" |
| Không ở quá khứ | "Không khóa được khoảng thời gian đã qua" |
| Dài ≤ 31 ngày | "Mỗi lần khóa tối đa 31 ngày" |
| Không giao khoảng khoá active khác | 409 "Khoảng giờ này đã được khóa trên: {sân con}" |
| Không giao booking `pending`/`confirmed` | 409 "Khoảng giờ này đang có {n} booking. Hãy xử lý các booking này trước khi khóa." |

- `GET ?status&page&size`: danh sách khoảng khoá.
- `POST /{blockId}/unlock` → `status = cancelled`. Đã mở → 409 "Khoảng khóa này đã được mở trước đó."; đã kết thúc → 409 "Khoảng khóa này đã kết thúc, không cần mở khóa.".
- Khung bị khoá hiện `blocked` trong lịch trống của người chơi.

### 4.3. Yêu cầu đặt sân — `/api/v1/owner/booking-requests`

| API | Mô tả |
|---|---|
| `GET ?venueId&status=pending_owner_confirmation&page&size` | Hàng chờ: mã đơn, người đặt (tên, SĐT), sân/sân con, giờ chơi, tiền (giá gốc, voucher, phải trả), **hạn duyệt** + thời gian còn lại, người chơi cùng, ghi chú |
| `GET /reject-reasons` | `[{code, label, noteRequired}]` (5 lý do, xem Sprint 1 §7.2) |
| `POST /{bookingId}/accept` | Chấp nhận (Sprint 1 §7.2). Chủ sân bị hạn chế mức 1 vẫn duyệt được yêu cầu đã có. |
| `POST /{bookingId}/reject` `{reasonCode, note ≤500}` | Từ chối; `other` bắt buộc ghi chú ≥ 3 ký tự |

**Màn `/owner/booking-requests`**: danh sách thẻ, sắp theo hạn duyệt gần nhất; đếm ngược hạn (đỏ khi < 10 phút); nút "Chấp nhận" (xác nhận) / "Từ chối" (hộp chọn lý do). Không còn yêu cầu → "Chưa có yêu cầu nào cần duyệt.". Số yêu cầu chờ hiện trên menu.

### 4.4. Thu tiền — `/api/v1/owner/payments`

| API | Mô tả |
|---|---|
| `GET ?venueId&status=all&from&to&page&size` | Giao dịch của các sân: mã đơn, người đặt, số tiền, phương thức (chuyển khoản / tiền mặt), trạng thái, thời điểm báo trả, chứng từ |
| `GET /{paymentId}` | Chi tiết + lịch sử trạng thái |
| `POST /{paymentId}/confirm` | "Đã nhận tiền" (Sprint 1 §8.2 `confirm-received`) |
| `POST /{paymentId}/reject` `{reason 3–500}` | "Chưa nhận được tiền" |

**Màn `/owner/payments`**: tab Chờ xác nhận (đã báo trả + giữ chỗ tiền mặt) / Đã xác nhận / Tất cả; mỗi dòng có nút "Đã nhận tiền" và "Chưa nhận được tiền". Booking giữ chỗ tiền mặt ghi rõ "Khách trả tiền mặt tại sân".

### 4.5. Lịch sử đặt sân — `GET /api/v1/owner/bookings?venueId&group&q&from&to&page&size`

| `group` | Trạng thái |
|---|---|
| `all` | mọi trạng thái |
| `active` | `pending_owner_confirmation`, `awaiting_payment`, `confirmed` |
| `completed` | `completed` |
| `closed` | `rejected`, `cancelled`, `expired`, `refunded` |
| `disputed` | `disputed` |

- `q`: mã booking hoặc tên người đặt. `from`/`to`: **ngày chơi** (giờ VN), tính cả hai đầu.
- `GET /owner/bookings/{id}`: chi tiết booking (người đặt, người chơi cùng, tiền, thanh toán, lịch sử trạng thái, khoản hoàn nếu có).
- `GET /owner/bookings/{id}/reconciliation`: đối soát của booking: giá gốc, voucher, phải trả, đã thu, đã hoàn, hoa hồng (đã ghi nhận thì lấy số chụp lại; booking đã xác nhận chưa chơi thì **ước tính** theo chính sách phí hiện hành), thực nhận.
- Màn `/owner/bookings`: bộ lọc nhóm, sân, khoảng ngày, ô tìm; mở `?booking={id}` hiện chi tiết ngay.

### 4.6. Hoàn tiền trực tiếp (phía chủ sân)

`POST /api/v1/owner/refunds/{refundId}/report-paid` (multipart: `proof` ảnh **bắt buộc**, `note ≤ 1000`):

- Khoản hoàn phải `awaiting_owner_refund` → ngược lại 409 "Khoản hoàn tiền này không còn chờ bạn báo đã hoàn.". Thiếu ảnh → "Hãy đính kèm ảnh chứng từ đã hoàn tiền.".
- → `owner_reported_refunded`, `owner_reported_at`, `proof_url`; thông báo người chơi `booking_refund_updated`.

Luồng tiếp theo ở §7.5.

---

## 5. Chủ sân — doanh thu, công nợ hoa hồng

### 5.1. Tổng quan — `GET /api/v1/owner/overview`

Số yêu cầu chờ duyệt, thanh toán chờ xác nhận, booking hôm nay, doanh thu tháng, công nợ chưa trả, **mức hạn chế** hiện tại, báo cáo chờ giải trình, đánh giá chưa trả lời. Màn `/owner` hiện các thẻ này + lối tắt. Đang bị hạn chế → băng cảnh báo: mức 1 "Sân tạm thời không nhận đặt sân mới do công nợ quá hạn"; mức 2 thêm "Sân đang bị ẩn khỏi tìm kiếm".

### 5.2. Doanh thu — `GET /api/v1/owner/revenue?venueId&from&to`

- Doanh thu = tổng **giá gốc** (`bookings.total_amount`, chưa trừ voucher vì Courtly bù phần giảm) của các thanh toán đã được xác nhận thu trong khoảng, tính theo ngày `payments.confirmed_at` (giờ VN).
- Mặc định 30 ngày gần nhất tới hôm nay; khoảng tối đa 366 ngày.
- Kết quả: tổng, số booking, so sánh **kỳ trước cùng độ dài** (`previous`), chuỗi theo ngày `[{date, revenue, bookings}]`, theo sân `[{venueId, venueName, revenue, bookings}]`.

### 5.3. Thực nhận — `GET /api/v1/owner/net-income?venueId&from&to&page&size`

- Mặc định 30 ngày gần nhất (tới hôm nay). Mỗi dòng là một thanh toán đã xác nhận.
- `hoa hồng dòng` = 0 nếu `waived`, ngược lại `commission_amount + voucher_discount − courtly_owed` (tức hoa hồng gốc tính trên giá gốc). Chưa ghi nhận → ước tính theo chính sách hiện hành.
- `thực nhận = đã thu − hoa hồng − đã hoàn (refund confirmed)`; thêm cột "đang chờ hoàn" (refund `approved`/`awaiting_owner_refund`/`owner_reported_refunded`).
- Tổng: đã thu, hoa hồng, đã hoàn, chờ hoàn, thực nhận, số dòng.

### 5.4. Công nợ hoa hồng

**Ghi nhận hoa hồng** (khi booking `completed`, một lần mỗi booking):

```
config = chính sách phí active
base   = fee_type = percentage ? round2(total_amount × fee_value / 100, HALF_UP) : fee_value
discount = bookings.discount_amount (voucher, Courtly chịu)
commission_amount = max(base − discount, 0)        -- chủ sân phải trả
courtly_owed      = max(discount − base, 0)        -- Courtly nợ chủ sân (bù trừ khi chủ sân thanh toán)
status = due, due_at = now + 7 ngày
Booking đang có báo cáo đơn mở → status = suspended (tạm hoãn) ngay khi ghi nhận.
```

| API (chủ sân) | Mô tả |
|---|---|
| `GET /owner/commission-debt` | Tổng chưa trả, quá hạn, sắp tới hạn (≤ 3 ngày), số dư trả trước (`commission_credit`), Courtly đang nợ, mức hạn chế |
| `GET /owner/commission-debt/bookings?venueId&bucket=all\|overdue\|upcoming` | Hoa hồng từng booking (`overdue` = đã quá hạn, `upcoming` = chưa tới hạn); bucket khác → "Chỉ nhận all, overdue hoặc upcoming" |
| `GET /owner/commissions?venueId&status` · `GET /owner/commissions/suspended` | Danh sách hoa hồng; khoản đang tạm hoãn kèm báo cáo liên quan |
| `GET /owner/settlements` · `/{id}` | Kỳ đối soát do quản trị chốt: khoảng ngày, phải trả, đã trả, còn lại, trạng thái, booking trong kỳ |
| `GET /owner/commission-payments` · `/status` · `/{id}` | Lịch sử báo thanh toán và trạng thái chờ xác nhận |

**Báo đã thanh toán** — `POST /api/v1/owner/commission-payments`:

```json
{ "settlementId": "uuid | null (trả chung, không theo kỳ)", "amount": 350000, "paidOn": "2026-12-02",
  "referenceCode": "FT2612345", "proofUrl": "https://…", "note": "…" }
```

| Kiểm tra | Câu lỗi |
|---|---|
| `amount` 1–999.999.999 | "Số tiền phải lớn hơn 0" |
| `paidOn` không ở tương lai, trong 365 ngày | "Ngày thanh toán không được ở tương lai." / "Ngày thanh toán quá xa." |
| `referenceCode` 3–100, **không trùng** báo cáo khác | 409 "Mã tham chiếu này đã được dùng cho một lần thanh toán khác." |
| `proofUrl` rỗng hoặc `http(s)://` | "Đường dẫn bằng chứng phải bắt đầu bằng http:// hoặc https://" |
| Theo kỳ: kỳ thuộc chủ sân, chưa `paid`, không `disputed` | "Kỳ đối soát này đã thanh toán xong." / "Kỳ đối soát đang tranh chấp, chưa thể thanh toán." |
| Còn khoản cần trả | 409 "Không còn khoản nào cần thanh toán hoặc các khoản còn lại đã được gửi và đang chờ xác nhận." |
| `amount` ≤ số còn phải trả (đã trừ phần đang chờ xác nhận) | "Số tiền vượt quá số còn phải thanh toán." |

Tạo `commission_payment_reports(pending_review)`; kỳ → `pending_review`; thông báo quản trị viên có `finance.commission.manage`.

**Màn `/owner/finance`**: tab Tổng quan (thẻ số liệu, biểu đồ doanh thu) · Thực nhận · Công nợ (bảng hoa hồng, kỳ đối soát, nút "Báo đã thanh toán" mở form) · Lịch sử thanh toán (trạng thái, lý do bị từ chối).

### 5.5. Hạn chế do công nợ quá hạn (tác vụ 5 phút một lần)

```
overdueAmount = Σ commission_amount của hoa hồng pending|due|adjusted có due_at < now
overdueDays   = số ngày từ due_at cũ nhất đang quá hạn
Xét mức 2 rồi mức 1 (chỉ mức enabled):
   đạt nếu (min_overdue_amount ≠ null ∧ overdueAmount ≥ min_overdue_amount)
        ∨  (min_overdue_days  ≠ null ∧ overdueDays  ≥ min_overdue_days ∧ overdueAmount > 0)
level = mức cao nhất đạt, không đạt = 0
```

| Mức | Hệ quả |
|---|---|
| 1 | Tạo booking mới tại sân của chủ sân → 409 "Sân tạm thời không nhận đặt sân mới." |
| 2 | Như mức 1 + sân bị ẩn khỏi tìm kiếm, chi tiết, lịch trống |

Đổi mức → ghi kiểm toán + thông báo bắt buộc `debt_restriction` ("Bạn bị hạn chế…" / "Đã gỡ hạn chế…" kèm số tiền quá hạn). Thanh toán được xác nhận → đánh giá lại ngay.

---

## 6. Đánh giá sân

### 6.1. Người chơi

| API | Quy tắc |
|---|---|
| `POST /api/v1/bookings/{bookingId}/venue-review` `{rating 1..5, comment ≤1000}` | Chỉ **người đặt**; booking `completed` ("Chỉ đánh giá được đơn đã hoàn thành."); trong **7 ngày** kể từ khi hoàn thành ("Đã quá 7 ngày kể từ khi đơn hoàn thành, không thể đánh giá nữa."); mỗi booking một đánh giá (409 "Bạn đã đánh giá đơn này rồi."). |
| `PUT /api/v1/venue-reviews/{id}` | Chỉ của mình; đánh giá đang bị báo cáo (pending/reviewing) → 409 "Đánh giá đang bị báo cáo nên tạm thời không thể sửa hoặc xoá."; đã bị ẩn → 409 "Đánh giá đã bị quản trị viên ẩn nên không thể sửa hoặc xoá." |
| `DELETE /api/v1/venue-reviews/{id}` | Cùng điều kiện như sửa; xoá xong viết lại được cho cùng booking (trong hạn). |

Sau mỗi thay đổi: tính lại `venues.average_rating` (trung bình 2 chữ số) và `review_count` **chỉ trên đánh giá `visible`**. Thông báo chủ sân `review_received`.

**Công khai**: `GET /api/v1/venues/{slugOrId}/reviews?rating&page&size=10` (chỉ `visible`: tên người viết, sao, nhận xét, ngày, câu trả lời của chủ sân) và `/reviews/summary` (trung bình, tổng, phân bố 1–5 sao).

**Màn hình**:

- Chi tiết booking hoàn thành: khối "Đánh giá sân" (chọn sao, nhận xét, "Còn {n} ngày để đánh giá"); đã viết → hiện đánh giá + nút Sửa / Xoá (ẩn kèm lý do khi bị khoá).
- Danh sách `/bookings` tab Đã hoàn thành: nhãn "Chưa đánh giá" / "{n} sao".
- Trang sân: điểm trung bình, phân bố sao (bấm để lọc), danh sách có phân trang, câu trả lời của chủ sân thụt vào.

### 6.2. Chủ sân — `/api/v1/owner/venue-reviews`

| API | Quy tắc |
|---|---|
| `GET ?venueId&filter=all\|answered\|unanswered\|reported&rating&page&size` | Bộ lọc khác → "Chỉ nhận all, answered, unanswered hoặc reported" |
| `POST /{id}/reply` `{content 1..1000}` | Chỉ đánh giá `visible`; đã có câu trả lời → 409 "Đánh giá này đã có câu trả lời. Hãy sửa câu trả lời thay vì trả lời lại." Thông báo người viết `venue_review_replied`. |
| `PUT /{id}/reply` | Sửa câu trả lời; chưa có → 409 "Đánh giá này chưa có câu trả lời để sửa." |
| `GET /report-reasons` | Danh mục lý do báo cáo |
| `POST /{id}/report` `{reason, description}` | Chỉ đánh giá `visible`; đã có báo cáo mở của mình → 409 "Bạn đã báo cáo đánh giá này và đang chờ xử lý."; `other` cần mô tả ≥ 10 ký tự. Thông báo quản trị viên `report.handle`. |

Lý do báo cáo đánh giá sân: Xúc phạm, lăng mạ · Vu khống, sai sự thật · Quảng cáo, spam · Lộ thông tin cá nhân · Lý do khác.

**Màn `/owner/reviews`**: bộ lọc, điểm trung bình; mỗi đánh giá có nút "Trả lời" / "Sửa trả lời" / "Báo cáo" (đang báo cáo → nhãn "Đang chờ xử lý").

### 6.3. Quản trị — `/api/v1/admin/venue-review-reports` (quyền `report.handle`)

Máy trạng thái báo cáo (dùng chung cho mọi loại báo cáo vi phạm):

```
pending ──nhận xử lý (start)──▶ reviewing ──hide (ẩn đánh giá)──▶ resolved (handling_action = review_hidden)
                                         └─keep (giữ đánh giá)──▶ rejected (handling_action = review_kept)
resolved (review_hidden) ──restore (khôi phục đánh giá)──▶ đánh giá visible lại
```

| API | Quy tắc |
|---|---|
| `GET ?status&reviewStatus&q&page&size` | Danh sách + đếm theo trạng thái |
| `GET /{id}` | Chi tiết: đánh giá, câu trả lời, các báo cáo khác cùng đánh giá (≤ 10), cờ `canStart/canConclude/canHide/canRestore` |
| `POST /{id}/start` | Chỉ `pending` → "Chỉ nhận xử lý được báo cáo đang chờ xử lý." |
| `POST /{id}/hide` `{note 3–1000}` | Chỉ `reviewing` ("Hãy nhận xử lý báo cáo trước khi kết luận."). Đánh giá → `hidden`, tính lại điểm sân; **mọi báo cáo mở khác của cùng đánh giá** cũng kết luận. Thông báo người viết `venue_review_hidden`, chủ sân `report_update`. |
| `POST /{id}/keep` `{note}` | Giữ nguyên, báo cáo `rejected`. |
| `POST /{id}/restore` `{note}` | Đánh giá đang `hidden` → `visible`. |

Đã kết luận → 409 "Báo cáo đã được kết luận, không thể thay đổi.". Quản trị viên là một bên của đánh giá → 403 "Bạn là một bên của đánh giá này nên không thể xử lý báo cáo.".

---

## 7. Báo cáo đơn đặt sân và hoàn tiền

### 7.1. Máy trạng thái

```
awaiting_owner_response ──chủ sân giải trình (≤48h)──▶ reviewing ──quản trị viên quyết định──▶ resolved (refund_full | refund_half)
        │                                                                                  └─▶ rejected (bác bỏ)
        ├─ người chơi huỷ (khi chủ sân chưa giải trình) ──▶ cancelled
        └─ quá 48h chủ sân không giải trình ──▶ resolved (refund_full nếu có yêu cầu hoàn và còn tiền hoàn được, ngược lại owner_no_response)
Trong lúc mở: booking → disputed, payment → disputed, hoa hồng của booking → suspended (tạm hoãn).
Kết thúc không hoàn tiền (rejected, owner_no_response, cancelled): hoa hồng trở lại trạng thái cũ, due_at = max(due_at cũ, now); booking/payment trở lại trạng thái trước.
```

### 7.2. Người chơi gửi báo cáo — `POST /api/v1/bookings/{bookingId}/disputes`

```json
{ "category":"venue_closed","description":"Tôi đến lúc 18:00 nhưng sân khoá cửa, gọi chủ sân không nghe máy.",
  "refundRequested":true,"refundAmount":120000 }
```

| Kiểm tra | Câu lỗi |
|---|---|
| Người đặt của booking | 404 "Không tìm thấy đơn đặt sân này." |
| Booking `confirmed` hoặc `completed` | 409 "Chỉ báo cáo được đơn đã xác nhận hoặc đã hoàn thành." |
| Trong **7 ngày** kể từ giờ kết thúc | 409 "Đã quá 7 ngày kể từ giờ kết thúc, không thể báo cáo đơn này nữa." |
| Không có báo cáo đang mở | 409 "Đơn này đã có báo cáo đang được xử lý." |
| `category` trong danh mục | "Hãy chọn một loại trong danh mục" |
| `description` ≤ 2000, tối thiểu theo loại (10; `other` 20) | "Vui lòng mô tả rõ hơn." |
| Yêu cầu hoàn: payment `confirmed` | 409 "Đơn chưa có khoản thanh toán được xác nhận nên không thể yêu cầu hoàn tiền." |
| `refundAmount` chỉ khi `refundRequested`; 1.000 ≤ số tiền ≤ số còn hoàn được | "Số tiền hoàn chỉ nhập khi yêu cầu hoàn tiền." / "Số tiền hoàn không hợp lệ." |

`GET /api/v1/booking-disputes/categories` → `[{code, label, hint, minDescriptionLength}]` (gợi ý hiện dưới ô mô tả).

Xử lý: tạo báo cáo `awaiting_owner_response`, `owner_response_deadline = now + 48h`; tạm hoãn hoa hồng; thông báo chủ sân `booking_dispute_opened` (kèm hạn).

**Ảnh bằng chứng** — `POST /booking-disputes/{id}/evidences` (multipart):

| Giới hạn | Giá trị |
|---|---|
| Ảnh ban đầu của người chơi | ≤ 5 (chỉ khi `awaiting_owner_response`) |
| Ảnh giải trình của chủ sân | ≤ 5 |
| Tổng mỗi báo cáo | ≤ 10 |
| Xoá ảnh | Chỉ khi `awaiting_owner_response` ("Chỉ xoá được ảnh khi báo cáo đang chờ chủ sân giải trình.") |

**Bổ sung** — `POST /booking-disputes/{id}/supplements` `{content 5..2000}`: khi `awaiting_owner_response` hoặc `reviewing`; tối đa **10 lần**; không sửa/xoá; có thể kèm ảnh (trong giới hạn tổng). Báo cáo đã đóng → 409 "Báo cáo đã đóng nên không thể bổ sung thông tin.". Thông báo chủ sân `booking_dispute_updated`.

**Huỷ** — `POST /booking-disputes/{id}/cancel`: chỉ khi chủ sân chưa giải trình ("Chỉ hủy được báo cáo khi chủ sân chưa giải trình."). Thông báo chủ sân `booking_dispute_cancelled`.

**Xem**: `GET /booking-disputes?page&size`, `GET /booking-disputes/{id}` → `DisputeDetailResponse` (thông tin đơn, dòng thời gian: báo cáo, ảnh, bổ sung, giải trình, quyết định; `canSupplement`, `canCancel`, `supplementsRemaining`, `evidenceRemaining`).

**Màn hình**:

- `/bookings/{id}/bao-cao`: chọn loại (thẻ có gợi ý), mô tả (đếm ký tự, báo thiếu tối thiểu), bật "Yêu cầu hoàn tiền" + số tiền (mặc định = số đã trả, tối đa số còn hoàn được), tải ảnh (xem trước, xoá).
- `/bao-cao` (danh sách) và `/bao-cao/{id}` (dòng thời gian, hạn chủ sân giải trình, nút Bổ sung / Huỷ báo cáo, khối hoàn tiền §7.5).
- Chi tiết booking: nút "Báo cáo vấn đề" khi `canReportIssue`, hiện "Hạn báo cáo: {reportDeadline}".

### 7.3. Chủ sân giải trình — `/api/v1/owner/booking-disputes`

| API | Quy tắc |
|---|---|
| `GET ?venueId&status=all\|awaiting\|answered\|closed&page&size` | `awaiting` = chờ giải trình; `answered` = `reviewing`; `closed` = đã kết thúc. Báo cáo còn < 6 giờ đánh dấu "Sắp hết hạn". |
| `GET /{id}` | Chi tiết + dòng thời gian |
| `POST /{id}/response` `{content 10..2000}` | Chỉ `awaiting_owner_response` ∧ trước hạn → ngược lại 409 "Báo cáo không còn chờ bạn giải trình." / "Đã quá hạn giải trình 48 giờ, quản trị viên sẽ xử lý báo cáo.". → `reviewing`; thông báo người chơi `booking_dispute_responded`, quản trị viên `refund.process`. |
| `POST /{id}/evidences`, `DELETE /{id}/evidences/{eid}` | Ảnh giải trình (≤ 5) |

**Nhắc giải trình**: một lần ở **giờ thứ 24** kể từ khi gửi nếu chưa giải trình (`booking_dispute_reminder`). Màn `/owner/disputes` + `/owner/disputes/{id}`: đếm ngược hạn, form giải trình kèm ảnh.

### 7.4. Quản trị viên quyết định — `/api/v1/admin/booking-disputes` (quyền `refund.process`)

| API | Mô tả |
|---|---|
| `GET ?status&q&venueId&page&size` | Danh sách: mã đơn, sân, chủ sân, người chơi, loại, trạng thái, yêu cầu hoàn, số ảnh mỗi bên, chờ từ lúc, số báo cáo trước đó của sân; `counts` theo trạng thái |
| `GET /venue-stats?page&size` | Thống kê theo sân: tổng, đang chờ, xử thua, bác bỏ, huỷ, tự xử, tỷ lệ thua, tiền đã hoàn, **số lần thua trong cửa sổ 90 ngày**, ngưỡng tạm ngưng |
| `GET /{id}` | Chi tiết: hai bên (liên hệ), tiền (phải trả, đã thu, đã hoàn trước, còn hoàn được), hoa hồng, lịch sử của sân và người báo cáo, dòng thời gian, `fullAmount`, `halfAmount`, `canDecide` |
| `POST /{id}/refund-full` `{note 5..1000}` | Hoàn toàn phần |
| `POST /{id}/refund-half` `{note}` | Hoàn một nửa |
| `POST /{id}/reject` `{note}` | Bác bỏ |

**Điều kiện**: báo cáo `reviewing` ("Chỉ quyết định được báo cáo đang chờ quản trị viên xử lý."). Hoàn tiền cần có yêu cầu hoàn ("Báo cáo này không có yêu cầu hoàn tiền."), payment đã xác nhận, còn tiền hoàn được ("Số tiền đã thu của đơn đã được hoàn hết.").

**Số tiền**:

```
refundable = Σ payments đã thu − Σ refunds chưa bị rejected/failed
full = min(requested, refundable)
half = min(max(floor(floor(requested / 2) / 1000) × 1000, 1000), refundable)
```

**Kết quả hoàn**: tạo `refunds(dispute_id, amount, status = awaiting_owner_refund)`; báo cáo `resolved`. Thông báo bắt buộc `booking_dispute_resolved` tới người chơi và chủ sân (kèm số tiền phải hoàn). Bác bỏ: khôi phục hoa hồng, thông báo `commission_restored` cho chủ sân.

**Tự tạm ngưng sân** (đánh giá sau mỗi kết luận): số báo cáo của sân có `resolution ∈ {refund_full, refund_half, owner_no_response}` trong **90 ngày** gần nhất (chỉ tính sau lần bật lại gần nhất) ≥ **3** → sân `inactive`, `suspension_reason = "Bị xử thua {n} báo cáo đơn đặt sân trong 90 ngày gần nhất (ngưỡng 3 lần)."`, thông báo bắt buộc `venue_suspended` tới chủ sân và quản trị viên. Bật lại ở §9.5.

**Màn `/admin/disputes`**: tab theo trạng thái, tab "Theo sân"; `/admin/disputes/{id}`: hai cột (người chơi / chủ sân) với mô tả, ảnh, bổ sung, giải trình; khối tiền; ba nút quyết định hiện số tiền tương ứng; ô ghi chú bắt buộc.

### 7.5. Hoàn tiền trực tiếp (dùng chung cho huỷ booking và báo cáo đơn)

```
awaiting_owner_refund ──chủ sân báo đã hoàn + ảnh chứng từ──▶ owner_reported_refunded
owner_reported_refunded ──người chơi xác nhận | quản trị viên xác nhận thay | tự xác nhận sau 7 ngày──▶ confirmed
owner_reported_refunded ──người chơi khiếu nại (lý do 5..1000)──▶ awaiting_owner_refund
```

| API | Ai |
|---|---|
| `GET /api/v1/bookings/{bookingId}/refund` · `GET /booking-disputes/{id}/refund` | Người chơi, chủ sân, quản trị viên |
| `POST /api/v1/owner/refunds/{id}/report-paid` | Chủ sân (§4.6) |
| `POST /api/v1/refunds/{id}/confirm` | Người chơi ("Chỉ xác nhận được khi chủ sân đã báo hoàn tiền.") |
| `POST /api/v1/refunds/{id}/dispute` `{reason}` | Người chơi ("Chỉ khiếu nại được khi chủ sân đã báo hoàn tiền.") |
| `POST /api/v1/admin/refunds/{id}/confirm` `{note?}` | Quản trị viên |
| `GET /api/v1/refunds/{id}/proof` | Ảnh chứng từ (người chơi, chủ sân, quản trị viên) |

**Khi `confirmed`** (chạy một lần, khoá dòng):

1. Payment → `refunded` nếu tổng đã hoàn ≥ số đã thu, ngược lại `partially_refunded`.
2. Điều chỉnh hoa hồng của booking:

   ```
   ratio = (đã thu − đã hoàn sau lần này) / (đã thu − đã hoàn trước lần này)
   commission_amount, voucher_discount, courtly_owed ← × ratio (hoàn toàn bộ → 0)
   status: đã settled → giữ settled, phần chủ sân đã trả thừa cộng vào commission_credit
           hoàn toàn bộ → waived ; còn lại → adjusted
   Hoa hồng thuộc kỳ đối soát chưa đóng → cập nhật amount_due, adjustment_total của kỳ (kỳ đủ tiền → paid).
   ```

3. Thông báo bắt buộc `booking_refund_updated` tới người chơi, chủ sân (và quản trị viên khi có khiếu nại).

**Màn hình khối hoàn tiền** (chi tiết booking / báo cáo): số tiền, bước hiện tại; chủ sân đã báo → ảnh chứng từ, ghi chú, nút "Tôi đã nhận được tiền" và "Chưa nhận được" (ô lý do), "Tự xác nhận vào {autoConfirmAt}".

---

## 8. Báo cáo vi phạm người chơi

### 8.1. Gửi báo cáo — `POST /api/v1/reports`

```json
{ "targetType":"user | partner_review", "targetId":"uuid", "reason":"no_show", "description":"…" }
```

| Đối tượng | Lý do |
|---|---|
| `user` (người chơi) | `abuse` Xúc phạm, lăng mạ · `cheating` Gian lận kết quả trận · `no_show` Hẹn chơi nhưng không đến · `harassment` Quấy rối · `other` Lý do khác |
| `partner_review` (đánh giá đối tác) | `false_information` Sai sự thật · `abuse` Xúc phạm, lăng mạ · `spam` Spam, quảng cáo · `other` Lý do khác |

- `GET /api/v1/reports/reasons` → `{user:[{code,label,descriptionRequired}], partnerReview:[…]}`.
- Không tự báo cáo mình → 400 "Bạn không thể báo cáo chính mình.". Đối tượng phải tồn tại → 404.
- Đã có báo cáo mở (pending/reviewing) của mình về cùng đối tượng → 409 "Bạn đã báo cáo và đang chờ quản trị viên xử lý.".
- `other` cần mô tả ≥ 10 ký tự; mô tả ≤ 1000.
- Thông báo quản trị viên `report.handle` (`report_update`).

Nút "Báo cáo" có ở trang hồ sơ người chơi khác, danh sách đối tác, đánh giá đối tác.

### 8.2. Quản trị — `/api/v1/admin/user-reports` và `/api/v1/admin/review-reports` (quyền `report.handle`)

- Danh sách `?status=all|pending|reviewing|resolved|rejected&reason&q&page&size`, chi tiết (người báo cáo, đối tượng, vai trò, tổng số lần bị báo cáo, ≤ 10 báo cáo liên quan).
- `POST /{id}/start` (pending → reviewing).
- **Người chơi**: `POST /{id}/resolve` `{action, note 3..1000}` với `action ∈ warning | account_banned | account_inactive | other`. `account_*` cần thêm quyền `user.manage` và đổi trạng thái tài khoản (ghi lý do "Xử lý báo cáo: …"). `POST /{id}/reject` `{note}`. Không xử lý báo cáo về chính mình → 403 "Bạn không thể xử lý báo cáo về chính mình.".
- **Đánh giá đối tác**: `hide` (gỡ đánh giá, tính lại điểm) / `keep` / `restore` như §6.3.
- Kết luận → thông báo người báo cáo `report_update`.

Màn `/admin/user-reports`, `/admin/review-reports` (tab: Đánh giá đối tác · Đánh giá sân).

---

## 9. Quản trị — tài khoản, chủ sân, sân

### 9.1. Tài khoản — `/api/v1/admin/users` (quyền `user.manage`)

| API | Quy tắc |
|---|---|
| `GET ?q&role=all\|player\|owner\|staff\|admin&status=all\|active\|inactive\|banned\|pending&page&size` | Danh sách + `statusCounts` |
| `GET /{id}` | Chi tiết + lần đổi trạng thái gần nhất (ai, lúc nào, lý do) |
| `POST /{id}/status` `{status active\|inactive\|banned, reason ≤500}` | `inactive`/`banned` bắt buộc lý do ≥ 3 ký tự; không tự đổi mình ("Bạn không thể đổi trạng thái tài khoản của chính mình."); tài khoản `pending` không kích hoạt được ("Tài khoản chưa xác minh email nên chưa thể kích hoạt."); trùng trạng thái → 409 "Tài khoản đã ở trạng thái này." |

Khoá người chơi đang có booking chờ xử lý → thông báo chủ sân `player_restricted`. Người bị khoá đăng nhập thấy lý do (Sprint 1 §2.3); phiên đang mở bị chặn ở lần gọi API kế tiếp.

**Người chơi** — `/api/v1/admin/players`: lọc theo trạng thái, trình độ, khoảng ngày tạo; chi tiết gồm hồ sơ, số booking theo trạng thái, số trận, số lần bị báo cáo, 10 booking gần nhất; `POST /{id}/lock` `{reason 3..500}`, `POST /{id}/unlock`.

### 9.2. Vai trò — quyền `user.role.assign`

- `GET /api/v1/admin/roles`: vai trò, số người, số quyền.
- `POST /admin/users/{id}/roles` `{role}`: thêm vai trò. Không gán thêm `owner` khi đã có chủ sân → 409 "Hệ thống chỉ có một chủ sân, không thể gán thêm vai trò chủ sân.".
- `DELETE /admin/users/{id}/roles/{role}`: gỡ; phải còn ít nhất một vai trò ("Tài khoản phải có ít nhất một vai trò."); không tự gỡ `admin` ("Bạn không thể tự gỡ vai trò quản trị viên của chính mình.").

### 9.3. Ma trận quyền — `GET /api/v1/admin/permissions`, `PUT /admin/permissions/roles/{role}` `{permissions[]}`

- Thay toàn bộ quyền của vai trò. Mã quyền không tồn tại → 400 "Có quyền không tồn tại.".
- Vai trò `admin` phải giữ `user.manage` và `user.role.assign` → 400 "Không thể gỡ quyền cốt lõi của quản trị viên (quản lý tài khoản, phân quyền vai trò).".
- Màn `/admin/permissions`: bảng quyền × vai trò có ô chọn; quyền cốt lõi khoá.

### 9.4. Tài khoản chủ sân — `/api/v1/admin/owner` (quyền `owner.verify`)

| API | Quy tắc |
|---|---|
| `GET` | Tài khoản, hồ sơ doanh nghiệp, trạng thái xác minh, tổng quan (sân theo trạng thái duyệt, công nợ, booking đang xử lý) |
| `POST /account` `{fullName 2..150, email, phone}` | Đã có chủ sân → 409 "Hệ thống chỉ có một chủ sân và đã có tài khoản chủ sân.". Tạo user `active`, email đã xác minh, vai trò `owner`, hồ sơ `pending`, **mật khẩu tạm 12 ký tự** (có hoa, thường, số, ký tự `@#$%&*`; bỏ ký tự dễ nhầm), `password_change_required = true`. Trả `{detail, temporaryPassword}` (chỉ hiện một lần). |
| `PUT /account` | Sửa họ tên, email đăng nhập, SĐT; không đổi gì → 400 "Không có thay đổi nào để lưu."; trùng → 409. Thông báo bắt buộc `account_update` cho chủ sân ("Tài khoản của bạn vừa được cập nhật", nêu trường đã đổi). |
| `POST /account/status` `{status, reason}` | Như §9.1 |
| `POST /account/reset-credentials` | Cấp mật khẩu tạm mới, bật lại `password_change_required` |
| `POST /verification` `{status pending\|verified\|rejected, reason}` | `rejected`/`pending` bắt buộc lý do ≥ 3 ký tự |

Màn `/admin/owner`: thẻ tài khoản (nút Sửa, Cấp lại mật khẩu, Khoá/Mở), thẻ hồ sơ + xác minh; hộp hiện mật khẩu tạm có nút sao chép.

### 9.5. Duyệt sân — `/api/v1/admin/venues`

| API | Quy tắc |
|---|---|
| `GET ?approval=all\|pending\|approved\|rejected&q&page&size` | Danh sách + `approvalCounts` |
| `GET /{id}` | Toàn bộ thông tin sân, ảnh, giờ, sân con + khoảng giá, **danh sách kiểm tra** `checks[]`, lịch sử duyệt/từ chối |
| `POST /{id}/approve` (`venue.approve`) | Chỉ `pending` ("Chỉ duyệt được sân đang chờ duyệt."); mọi kiểm tra đạt → ngược lại 409 "Sân chưa đủ điều kiện hiển thị, chưa thể duyệt." → `approved`, `active`, `approved_by/at` |
| `GET /reject-reasons` | 5 lý do + `other` |
| `POST /{id}/reject` `{reasonCode, note ≤500}` (`venue.reject`) | Chỉ `pending`; `other` bắt buộc ghi chú ≥ 3 ký tự → `rejected`, `rejection_code`, `rejection_reason` |
| `POST /{id}/reactivate` `{note 5..1000}` | Chỉ sân đang tạm ngưng do báo cáo ("Chỉ bật lại được sân đang bị tạm ngừng do báo cáo.") → `active`, xoá `suspension_*`; mốc đếm báo cáo bắt đầu lại |

**Danh sách kiểm tra trước khi duyệt**:

1. Địa chỉ và toạ độ nằm trong thành phố Đà Nẵng.
2. Có ít nhất một sân con đang hoạt động.
3. Mọi sân con đang hoạt động đều có bảng giá.
4. Có ít nhất một ngày có giờ hoạt động.

**Lý do từ chối**: Thông tin sân chưa đầy đủ · Địa chỉ hoặc toạ độ không chính xác · Bảng giá hoặc giờ hoạt động không hợp lệ · Nội dung hoặc hình ảnh không phù hợp · Sân bị trùng với sân đã có trên hệ thống · Lý do khác.

Kết quả duyệt/từ chối → thông báo chủ sân `venue_approval`. Màn `/admin/venues`: tab trạng thái; chi tiết có danh sách kiểm tra (✓/✗), nút Duyệt (khoá khi chưa đạt), Từ chối (hộp lý do), Bật lại (khi tạm ngưng).

---

## 10. Quản trị — tài chính

### 10.1. Chính sách phí — `/api/v1/admin/fee-policies` (quyền `finance.fee.config`)

| API | Quy tắc |
|---|---|
| `GET` | Chính sách đang áp dụng, danh sách (kèm số hoa hồng và tổng đã ghi nhận theo từng chính sách), hai mức hạn chế |
| `POST` `{name 2..150, feeType, feeValue}` | `percentage`: 0 ≤ giá trị ≤ 100, tối đa 2 chữ số thập phân; `fixed`: 0 ≤ giá trị ≤ 10.000.000 đồng/booking |
| `PUT /{id}` | Sửa chính sách **chưa áp dụng** ("Chính sách này đang được áp dụng."); không đổi gì → 400 |
| `POST /{id}/activate` | Chính sách cũ `inactive` + `effective_to = now`; chính sách mới `active` + `effective_from = now`. Hoa hồng đã ghi nhận **không đổi** (đã chụp lại). Xung đột đồng thời → 409 "Chính sách phí vừa được quản trị viên khác thay đổi, vui lòng tải lại." |
| `PUT /debt-restrictions` `{levels:[{level 1, enabled, minOverdueAmount, minOverdueDays}, {level 2, …}]}` | Phải gửi đủ 2 mức; mức bật cần ít nhất một ngưỡng; số tiền > 0, ≤ 100.000.000.000; số ngày 1..3650; ngưỡng mức 2 ≥ ngưỡng mức 1 (cùng loại) |

Màn `/admin/fees`: thẻ chính sách hiện hành, bảng lịch sử, form tạo; khối "Hạn chế do công nợ" hai mức với công tắc và hai ô ngưỡng.

### 10.2. Giao dịch hoa hồng — `/api/v1/admin/finance/commission-transactions` (`finance.commission.view`)

- Danh sách lọc theo sân, chủ sân, trạng thái, kỳ, khoảng ngày, quá hạn; `totals` (số, giá gốc, hoa hồng).
- Chi tiết: hoa hồng (phí chụp lại, gốc, voucher, phải trả, Courtly nợ, hạn), booking, thanh toán, kỳ, khoản hoàn, báo cáo đơn, lịch sử kiểm toán.
- **Điều chỉnh** `POST /{id}/adjustments` `{newAmount ≥0 nguyên đồng, reason 5..500}` (`finance.commission.manage`): chỉ hoa hồng chưa thu (không `settled`/`waived`/`suspended`); khác số cũ; kỳ đã `paid` không điều chỉnh. → `status = adjusted`; kỳ chứa nó cập nhật `adjustment_total`, `amount_due` (không thấp hơn số đã trả).
- **Ghi nhận hoàn** `POST /{id}/refunds` `{amount ≥1, reason 5..500}`: booking phải có thanh toán đã thu; không vượt số còn hoàn được. Áp công thức tỷ lệ ở §7.5.

### 10.3. Kỳ đối soát — `/api/v1/admin/finance/settlements`

`POST` `{ownerId, periodFrom, periodTo, note ≤500}`:

- `periodTo ≥ periodFrom`, `periodTo ≤ hôm nay`, trong 2 năm gần đây.
- Không trùng kỳ cùng khoảng của chủ sân → 409 "Chủ sân này đã có kỳ cùng khoảng thời gian.".
- Gom hoa hồng `pending|due|adjusted` **chưa thuộc kỳ nào** ghi nhận trong khoảng (giờ VN, tính cả `periodTo`) → không có → 409 "Không có hoa hồng chưa đối soát nào trong khoảng thời gian này.".
- `commission_total = Σ`, `amount_due = commission_total`, `status = open`. Thông báo chủ sân `commission_update`.

`GET ?status&ownerId&overdueOnly&page&size` (cột còn lại, quá hạn, số booking, số báo thanh toán chờ) và `GET /{id}` (báo thanh toán, booking trong kỳ, Courtly đang nợ, mức hạn chế, lịch sử).

### 10.4. Xác nhận thanh toán công nợ — `/api/v1/admin/finance/commission-payments`

| API | Quy tắc |
|---|---|
| `GET ?status=all\|pending_review\|confirmed\|rejected&ownerId&settlementId&from&to&q` | Danh sách + tóm tắt chủ sân: đã xác nhận, đang chờ, còn nợ, số dư trả trước, Courtly đang nợ, mức hạn chế |
| `POST /{id}/confirm` `{note ≤500}` | Chỉ `pending_review` ("Báo cáo này đã được xử lý."); không vượt số còn nợ |
| `POST /{id}/reject` `{reason 5..500}` | → `rejected`; kỳ trở lại trạng thái trước; thông báo chủ sân kèm lý do |
| `POST` `{ownerId, settlementId?, amount, paidOn, referenceCode, proofUrl?, note?}` | Quản trị viên **ghi thay** một khoản đã nhận (xác nhận ngay, `recorded_by`) |

**Phân bổ khi xác nhận**:

```
remaining = số còn phải trả (của kỳ, hoặc tổng công nợ khi trả chung)
budget = remaining − amount
Bù trừ voucher: duyệt các hoa hồng có courtly_owed > 0 chưa bù (không waived/suspended), cũ trước:
    courtly_owed ≤ budget → đánh dấu courtly_owed_cleared_at, offset += courtly_owed, budget −= courtly_owed
pool = amount + offset ; ghi courtly_offset_amount = offset
Theo kỳ:  amount_paid += pool; đủ → kỳ paid (+ hoa hồng của kỳ settled), thiếu → partial (settled theo thứ tự hạn sớm trước tới hết tiền)
Trả chung: credit = commission_credit + pool; trừ dần vào hoa hồng chưa thu theo hạn sớm trước; phần dư giữ lại làm commission_credit
Sau đó đánh giá lại mức hạn chế; thông báo chủ sân "Thanh toán công nợ đã được xác nhận".
```

Màn `/admin/settlements`, `/admin/commission-payments`, `/admin/commission-transactions`: bảng lọc, nút Chốt kỳ (form chủ sân + khoảng ngày), Xác nhận / Từ chối, Ghi nhận thanh toán.

### 10.5. Doanh thu phí — `GET /api/v1/admin/finance/fee-revenue?from&to&granularity=day|week|month&venueId`

Tóm tắt: số booking, giá gốc, **đã ghi nhận**, **đã thu**, **còn phải thu**, tỷ lệ phí thực tế, đang tạm hoãn (số, tiền), đã miễn (số, tiền); chuỗi theo kỳ; bảng theo sân. Màn `/admin/fee-revenue`.

---

## 11. Voucher

### 11.1. Quản trị — `/api/v1/admin/vouchers` (quyền `voucher.manage`)

| Trường | Quy tắc |
|---|---|
| `code` | `^[A-Z0-9_-]{3,40}$` (tự viết hoa), không trùng; **không đổi sau khi tạo** |
| `name` | 2–150 ; `description` ≤ 1000 |
| `discountPercent` | 0 < p ≤ 100, tối đa 2 chữ số thập phân |
| `maxDiscountAmount` | null hoặc 0 < x ≤ 100.000.000 |
| `validFrom`, `validUntil` | bắt buộc, `validUntil > validFrom` |
| `totalLimit` | null (không giới hạn) hoặc 1..100.000, ≥ số lượt đã dùng |
| `minElo` | null hoặc 0..5000 |
| `minBookingMatches` | null hoặc 1..100.000 |
| `minActiveWeeks` | null hoặc 1..520 |

- Voucher đã có lượt dùng → không đổi `discountPercent`, `maxDiscountAmount` ("Voucher đã có lượt dùng nên không đổi được mức giảm; hãy tạo voucher mới").
- `POST /{id}/lock`, `/unlock`. Danh sách `?state=all|active|locked|scheduled|expired|exhausted` kèm đã dùng, còn lại, tổng tiền giảm; chi tiết có danh sách lượt dùng (người, mã đơn, giá gốc, giảm, applied/released).
- Tạo voucher → thông báo `voucher_available` tới người chơi **đủ điều kiện**. Sau mỗi booking hoàn thành hoặc trận được chốt, hệ thống kiểm tra lại người chơi liên quan và báo khi họ **vừa đủ điều kiện** một voucher đang hiệu lực. Mỗi người chỉ được báo một lần cho mỗi voucher.

### 11.2. Điều kiện của người chơi

```
elo             = player_statistics.rating_score (chưa có = 1000)
bookingMatches  = số trận data_source = booking, completed, đã xác nhận, không bị loại khỏi Elo, có người chơi tham gia
activeWeeks     = số tuần liên tiếp (tuần bắt đầu thứ Hai, giờ VN) có ít nhất một trận như trên,
                  đếm lùi từ tuần này (hoặc tuần trước nếu tuần này chưa có), tối đa 104
Đủ điều kiện khi mọi ngưỡng khác null đều đạt. unmet[] = {code: elo|booking_matches|active_weeks, required, actual}
```

### 11.3. Người chơi

- `GET /api/v1/vouchers/public` (khách): voucher đang hiệu lực, không khoá, còn lượt: mã, tên, % giảm, trần, hạn, điều kiện.
- `GET /api/v1/vouchers`: như trên + `eligible`, `unmet[]`, `used` (đã dùng).
- `POST /api/v1/vouchers/preview` `{code, courtId?, amount}` → `{code, name, discountPercent, originalAmount, discountAmount, payableAmount}` hoặc lỗi như Sprint 1 §6.2.
- **Màn `/uu-dai`** (Ưu đãi của tôi): thẻ voucher (giảm, trần, hạn, điều kiện với tiến độ "Elo 1.000/1.300"), nhãn "Dùng được" / "Chưa đủ điều kiện" / "Đã dùng", nút "Đặt sân với mã này" (về tìm sân, mã được điền sẵn ở bước xác nhận). Khách xem được danh sách, thấy lời nhắc đăng nhập để biết điều kiện của mình.

---

## 12. Ghép đội đôi

### 12.1. `POST /api/v1/double-teams/suggestions` `{matchType: mens|womens|mixed, playerIds: [3 uuid]}`

Người gọi là người thứ tư. **Kiểm tra từng người** (lỗi 400 "Danh sách người chơi không hợp lệ để lập đội." với `fieldErrors[{playerId}]`):

| Mã | Điều kiện |
|---|---|
| `self` / `duplicate` | Chọn chính mình hoặc trùng |
| `not_found` | Không tồn tại hoặc tài khoản dữ liệu mẫu |
| `not_player` | Không có vai trò người chơi |
| `inactive` | Không `active` |
| `missing_gender` | Chưa khai giới tính |
| `gender_mismatch` | `mens` cần cả 4 nam, `womens` cả 4 nữ |
| `mixed_needs_two_each` (`fieldErrors.matchType`) | `mixed` cần đúng 2 nam 2 nữ |

**Thuật toán (baseline)**:

```
Mỗi người:  n = tổng số trận; weight = min(1, n/5)
            strength = 1000 + (elo − 1000) × weight          -- người dưới 5 trận kéo về 1000
            confidence = min(1, n/20)
Mỗi cặp (6 cặp): skill, style, time, location như Sprint 2 §5.3 (time/location có thể thiếu)
            total = (0,4·skill + 0,2·style [+ 0,2·time] [+ 0,2·location]) / tổng trọng số có mặt
Đội = 2 người:  strength = trung bình strength + (compatibility − 50)/50 × 10,  compatibility = total của cặp
Phương án: người gọi ghép với từng người còn lại (3 phương án; mixed bỏ phương án cùng giới → 2)
            gap = |strength1 − strength2|
            team1WinProbability = 1 / (1 + 10^((strength2 − strength1)/400)) × 100  (1 chữ số)
            nhãn: gap ≤ 25 "Rất cân bằng"; ≤ 75 "Cân bằng"; còn lại "Chênh lệch"
            sắp: gap tăng dần, rồi tổng compatibility hai đội giảm dần; phương án đầu recommended
Có model AI chia đội đang active và dịch vụ AI trả kết quả hợp lệ (0 ≤ p ≤ 1, 0 ≤ balance ≤ 100, đủ hạng) →
            dùng xác suất AI: gap = |2p − 1| × 100, sắp lại như trên; lỗi → baseline (ghi fallbackReason)
```

Kết quả `DoubleTeamSuggestionResponse{batchId, matchType, scoringSource, modelVersion, players[], pairs[], options[{rank, recommended, team1, team2, balanceScore, balanceLabel, team1WinProbability, reason}]}`; lưu `double_team_suggestions` + `matching_runs`.

`GET /double-teams/suggestions?page&size` (lịch sử của mình), `GET /double-teams/suggestions/{batchId}` (chỉ của mình, ngược lại 404 "Không tìm thấy đề xuất chia đội.").

### 12.2. Màn hình `/partners/double-teams`

- Chọn loại (Đôi nam / Đôi nữ / Đôi nam nữ), chọn 3 người từ **đối tác đã kết nối** (ô tìm, mỗi người hiện giới tính, Elo); người không hợp lệ cho loại đã chọn bị mờ kèm lý do ("Chưa khai giới tính", "Không phù hợp đôi nam nữ").
- Kết quả: thẻ từng phương án (hai đội, sức mạnh, % thắng, nhãn cân bằng, lý do), phương án khuyến nghị nổi bật; bảng điểm hợp nhau từng cặp; nguồn chấm điểm (AI / công thức).
- `/partners/double-teams/history` và `/{batchId}`: xem lại.

---

## 13. Phân tích ghép cặp (quản trị, quyền `matching.view`)

| API `/api/v1/admin/matching/…` | Nội dung |
|---|---|
| `partner-accuracy?from&to&source` | Gợi ý đối tác: số gợi ý, đã gửi lời mời (tỷ lệ), chấp nhận/từ chối/hết hạn/huỷ/chờ, tỷ lệ chấp nhận, **đã chơi cùng** trong cửa sổ quy đổi; nhóm theo hạng và theo khoảng điểm; `sufficient` khi đủ cỡ mẫu tối thiểu |
| `team-accuracy?from&to&source` | Chia đội: số lần, phương án, số đã đối chiếu với trận thật, tỷ lệ dự đoán đúng đội thắng, Brier, độ lệch trung bình; khuyến nghị vs còn lại; tỷ lệ người dùng chọn phương án khuyến nghị |
| `model-analysis?from&to&source` | Theo từng phiên bản model: điểm trung bình từng thành phần, phân bố điểm, tỷ lệ thiếu dữ liệu giờ/khu vực, tỷ lệ chấp nhận |
| `performance?from&to` | Số lần chạy, lỗi, p50/p95/max thời gian, tỷ lệ dùng baseline; theo ngày; chất lượng model; **cảnh báo** khi vượt ngưỡng (tỷ lệ chấp nhận thấp, lỗi cao, model quá cũ, p95 chậm) |
| `stats?from&to&granularity` | Lượt tìm, gợi ý, lời mời, chấp nhận…, kết nối mới, lượt chia đội; thời gian phản hồi trung bình |
| `partner-history`, `partner-history/{id}`, `team-history`, `team-history/{batchId}` | Nhật ký từng gợi ý/lần chia đội với điểm thành phần, nguồn, phiên bản, kết quả |

Màn `/admin/matching`: tab Độ chính xác · Model · Hiệu năng · Thống kê · Lịch sử. Quản lý model (`/admin/ai-models`, quyền `matching.manage`) xem Sprint 2 §4.5.

---

## 14. Thống kê hệ thống — `GET /api/v1/admin/stats/system?from&to&granularity` (quyền `stats.system.view`)

- Tổng quan: người dùng (theo vai trò, trạng thái, mới hôm nay/7/30 ngày), sân (theo duyệt, trạng thái), booking và trận (theo trạng thái), báo cáo (chờ, đang xử lý, theo loại).
- Xu hướng: người dùng mới, sân mới, booking mới, trận mới theo ngày/tuần/tháng và tổng kỳ.
- Màn `/admin/stats` + trang chủ quản trị `/admin` (thẻ việc cần làm: sân chờ duyệt, báo cáo chờ, thanh toán công nợ chờ, báo cáo đơn chờ quyết định — chỉ hiện mục có quyền).

---

## 15. Thông báo

### 15.1. API — `/api/v1/notifications`

| API | Mô tả |
|---|---|
| `GET ?unreadOnly&type&page&size` | Danh sách mới nhất trước: `{id, type, title, body, link, data, read, createdAt}` |
| `GET /unread-count` | `{count}` (chuông thăm dò định kỳ và khi quay lại tab) |
| `POST /{id}/read` · `POST /read-all` | Đánh dấu đã đọc |
| `GET /preferences` | Các loại **thuộc vai trò của người dùng**: `{type, label, description, inAppEnabled, emailEnabled, mandatory}` |
| `PUT /preferences` `[{type, inAppEnabled, emailEnabled}]` | Loại bắt buộc không tắt được kênh trong ứng dụng |

**Gửi**: mỗi sự kiện tạo `notifications` (khi bật trong ứng dụng hoặc bắt buộc) và gửi email (khi bật email; lỗi gửi email không làm hỏng nghiệp vụ). `link` mở đúng màn hình. Thông báo cho quản trị viên chỉ gửi người **có quyền tương ứng**.

### 15.2. Danh mục loại

| Loại | Nhãn | Vai trò nhận | Bắt buộc |
|---|---|---|---|
| `booking_request` | Yêu cầu đặt sân mới | chủ sân | ✓ |
| `booking_confirmed` | Xác nhận đặt sân | người chơi | |
| `booking_cancelled` | Hủy đặt sân | người chơi, chủ sân | |
| `booking_partner` | Mời chơi cùng | người chơi | |
| `booking_completed` | Sau buổi chơi | người chơi | |
| `booking_reminder` | Nhắc nhở đặt sân | người chơi, chủ sân | |
| `payment_status` | Trạng thái thanh toán | người chơi, chủ sân | |
| `review_received` | Đánh giá mới | người chơi, chủ sân | |
| `venue_approval` | Duyệt sân | chủ sân, quản trị | |
| `commission_update` | Công nợ hoa hồng | chủ sân, quản trị | |
| `player_restricted` | Người chơi bị khóa | chủ sân | |
| `report_update` | Báo cáo vi phạm | người chơi, quản trị | |
| `voucher_available` | Ưu đãi | người chơi | |
| `partner_request` / `partner_request_response` / `partner_request_expired` | Ghép cặp | người chơi | |
| `partner_connection` | Hủy kết nối đối tác | người chơi | |
| `venue_review_replied` / `venue_review_hidden` | Đánh giá sân | người chơi | |
| `booking_dispute_opened` / `_updated` / `_cancelled` / `_reminder` | Báo cáo đơn (phía chủ sân) | chủ sân | |
| `booking_dispute_responded` | Chủ sân giải trình | người chơi | |
| `booking_dispute_resolved` | Kết luận báo cáo đơn | người chơi, chủ sân | ✓ |
| `booking_refund_updated` | Hoàn tiền trực tiếp | người chơi, chủ sân, quản trị | ✓ |
| `commission_restored` | Hoa hồng quay lại công nợ | chủ sân | ✓ |
| `venue_suspended` | Sân bị tạm ngưng | chủ sân, quản trị | ✓ |
| `match_scheduled` / `match_reminder` | Trận đấu | người chơi | |
| `debt_restriction` | Hạn chế do công nợ | chủ sân | ✓ |
| `account_update` | Thông tin tài khoản | chủ sân | ✓ |

Tổng 32 loại; người chơi thấy 20 loại trong cài đặt.

### 15.3. Nhắc nhở (chống trùng bằng `notification_reminders`, mỗi mốc một lần)

| Nhắc | Mốc | Người nhận |
|---|---|---|
| Lịch chơi | 24 giờ (gửi trong cửa sổ tới 2 giờ trước) và 2 giờ trước giờ chơi | Người đặt, người chơi cùng chưa từ chối |
| Yêu cầu sắp hết hạn duyệt | Còn ≤ 10 phút | Chủ sân |
| Giải trình báo cáo | Giờ thứ 24 sau khi gửi | Chủ sân |
| Hoa hồng | Sắp tới hạn (≤ 3 ngày) và đã quá hạn (trong 30 ngày) | Chủ sân |
| Xác nhận kết quả trận | Khi còn 48 giờ và còn 12 giờ trước mốc tự xác nhận (72 giờ sau khi ghi trận) | Người chơi chưa xác nhận |

### 15.4. Màn hình

- **Chuông** trên thanh điều hướng: số chưa đọc (99+), bấm mở danh sách ngắn; "Xem tất cả" → `/notifications`.
- `/notifications`: tab Tất cả / Chưa đọc, lọc theo loại, "Đánh dấu đã đọc tất cả"; bấm thông báo → đánh dấu đọc + mở `link`.
- **Cài đặt**: bảng loại × kênh (Trong ứng dụng, Email); loại bắt buộc có nhãn "Bắt buộc" và công tắc trong ứng dụng khoá.

---

## 16. Tác vụ tự động của Sprint 3

| Tác vụ | Chu kỳ | Hành động |
|---|---|---|
| Báo cáo đơn | 10 phút | Nhắc giải trình (giờ 24); tự xử báo cáo quá 48 giờ (§7.1); tự xác nhận hoàn tiền `owner_reported_refunded` quá 7 ngày; đánh giá tạm ngưng sân |
| Hạn chế công nợ | 5 phút | Tính lại mức hạn chế từng chủ sân (§5.5), thông báo khi đổi mức |
| Nhắc nhở | 5 phút | Các mốc ở §15.3 |
| Booking | 60 giây | Như Sprint 1 §10 (ghi nhận hoa hồng khi hoàn thành) |

---

## 17. Ma trận quyền (tóm tắt)

| Chức năng | Khách | Người chơi | Chủ sân | Quản trị (quyền) |
|---|---|---|---|---|
| Xem đánh giá sân, voucher công khai | ✓ | ✓ | ✓ | ✓ |
| Viết/sửa/xoá đánh giá sân | | người đặt, 7 ngày | | |
| Trả lời, báo cáo đánh giá sân | | | sân của mình | |
| Ẩn/khôi phục đánh giá | | | | `report.handle` |
| Báo cáo đơn, bổ sung, huỷ | | người đặt | | |
| Giải trình báo cáo đơn | | | sân của mình | |
| Quyết định báo cáo đơn | | | | `refund.process` |
| Báo hoàn / xác nhận hoàn | | xác nhận, khiếu nại | báo đã hoàn | xác nhận thay (`refund.process`) |
| Báo cáo người chơi | | ✓ | | xử lý: `report.handle` (+ `user.manage` để khoá) |
| Sân, sân con, giá, giờ, ảnh, khoá giờ | | | ✓ | xem khi duyệt |
| Duyệt / từ chối / bật lại sân | | | | `venue.approve`, `venue.reject` |
| Duyệt yêu cầu, xác nhận thu tiền | | | ✓ | |
| Doanh thu, công nợ, báo thanh toán | | | ✓ | |
| Chính sách phí, ngưỡng hạn chế | | | | `finance.fee.config` |
| Kỳ đối soát, xác nhận thanh toán, điều chỉnh | | | | `finance.commission.manage` |
| Tài khoản, vai trò, quyền | | | | `user.manage`, `user.role.assign` |
| Tài khoản chủ sân, xác minh | | | | `owner.verify` |
| Voucher | | xem, dùng | | `voucher.manage` |
| Ghép đội đôi | | ✓ | | |
| Phân tích ghép cặp / model AI | | | | `matching.view` / `matching.manage` |
| Thống kê hệ thống | | | | `stats.system.view` |
| Thông báo, cài đặt nhận | | ✓ | ✓ | ✓ |

---

## 18. Tiêu chí kiểm thử tổng hợp

**Chủ sân**
- Tài khoản mới đăng nhập → bị buộc đổi mật khẩu; gọi API `/owner/venues` trước khi đổi → 403.
- Tạo sân toạ độ ngoài Đà Nẵng → 400; quận "Quận 1" → 400; 31 sân con → 400.
- Sân mới không xuất hiện trong tìm kiếm tới khi được duyệt; duyệt khi sân con chưa có giá → 409.
- Quy tắc giá thứ hai chồng khung 17:00–19:00 lên 18:00–20:00 cùng ngày → 409; ngừng quy tắc cũ rồi tạo lại được; booking cũ giữ giá cũ.
- Khoá giờ trùng booking đã xác nhận → 409; khoá 32 ngày → 400; khung bị khoá hiện `blocked` ở lịch người chơi.
- Tạm ngừng sân con còn booking sắp tới → 409.
- Sắp xếp ảnh thiếu một ảnh → 400; xoá ảnh bìa → ảnh kế tiếp thành bìa.

**Tài chính**
- Booking 120.000, voucher giảm 12.000, phí 10% → hoa hồng 0, Courtly nợ 0 (12.000 − 12.000); voucher giảm 30.000 → hoa hồng 0, Courtly nợ 18.000; không voucher → hoa hồng 12.000, hạn 7 ngày.
- Đổi chính sách phí → hoa hồng đã ghi nhận không đổi, booking hoàn thành sau đó dùng phí mới.
- Bật mức 1 với ngưỡng 1 ngày, để hoa hồng quá hạn → trong 5 phút chủ sân bị hạn chế, người chơi đặt sân → 409; mức 2 → sân biến khỏi tìm kiếm; xác nhận thanh toán đủ → gỡ hạn chế và thông báo.
- Báo thanh toán trùng mã tham chiếu → 409; vượt số còn nợ → 400.
- Trả chung dư 50.000 → số dư trả trước 50.000, tự trừ vào hoa hồng mới.
- Hoàn 50% booking đã đối soát → phần hoa hồng thừa thành số dư trả trước.

**Báo cáo đơn**
- Báo cáo đơn `awaiting_payment` → 409; quá 7 ngày sau giờ kết thúc → 409; báo cáo thứ hai khi đang mở → 409.
- Yêu cầu hoàn 120.000, quyết định một nửa → 60.000; yêu cầu 1.500 một nửa → 1.000.
- Chủ sân không giải trình 48 giờ, có yêu cầu hoàn → tự `refund_full`; không yêu cầu hoàn → `owner_no_response`, hoa hồng quay lại.
- Hoa hồng `suspended` trong lúc báo cáo mở; bác bỏ → trở lại, hạn không sớm hơn hiện tại.
- 3 lần xử thua trong 90 ngày → sân tự tạm ngưng; bật lại → đếm lại từ đầu.
- Chủ sân báo đã hoàn không kèm ảnh → 400; người chơi khiếu nại → quay lại chờ hoàn; 7 ngày không phản hồi → tự xác nhận, payment `refunded`/`partially_refunded`, hoa hồng điều chỉnh.

**Đánh giá, báo cáo vi phạm, voucher, ghép đội**
- Đánh giá đơn chưa hoàn thành → 409; ngày thứ 8 → 409; đánh giá đang bị báo cáo → không sửa/xoá được.
- Ẩn đánh giá → điểm trung bình và số đánh giá của sân tính lại, trang sân không còn hiện.
- Quản trị viên tự xử lý báo cáo về mình → 403.
- Voucher yêu cầu Elo 1.300, người chơi 1.000 → hiện "Chưa đủ điều kiện", áp dụng → 409; đã có lượt dùng → không đổi được % giảm.
- Chia đội `mixed` với 3 nam 1 nữ → 400 `mixed_needs_two_each`; người chưa khai giới tính → `missing_gender`.
- Bốn người Elo 1000 (0 trận) → mọi phương án sức mạnh ~1000 ± điều chỉnh hợp nhau, % thắng ~50, nhãn "Rất cân bằng".

**Thông báo và giao diện**
- Người chơi thấy 20 loại trong cài đặt, chủ sân không thấy loại của người chơi; tắt `booking_request` ở chủ sân → bị từ chối.
- Quản trị viên không có `venue.approve` không nhận thông báo sân chờ duyệt và không thấy mục Duyệt sân.
- Mọi màn chủ sân và quản trị dùng được ở 390px, không tràn ngang.
