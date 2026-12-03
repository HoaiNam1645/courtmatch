# Sprint 2 — Ghép cặp người chơi thông minh (đặc tả triển khai)

> Đặc tả đủ chi tiết để cài đặt lại từng chức năng: dữ liệu, API, quy tắc kiểm tra, công thức, trạng thái, màn hình, thông báo, tiêu chí kiểm thử.
> Phạm vi: dữ liệu thi đấu và Elo, model AI xếp hạng đối tác, tìm và ghép cặp, trận đấu, đánh giá đối tác (mã gốc 2.2.1–2.2.45).
> Bối cảnh chung: [00-tong-quan.md](00-tong-quan.md). Cập nhật: 03/12/2026.

---

## 0. Quy ước chung

| Mục | Quy ước |
|---|---|
| Kiến trúc | Backend Spring Boot (REST, JSON) + PostgreSQL/PostGIS; frontend React; dịch vụ AI FastAPI riêng (chỉ backend gọi). |
| Xác thực | `Authorization: Bearer <JWT>`. Mọi API trong tài liệu này cần đăng nhập, vai trò **player** (trừ phần quản trị ghi rõ). Chưa đăng nhập → `401`. |
| Thời gian | Lưu UTC (`timestamptz`), hiển thị và tính "ngày", "thứ trong tuần" theo giờ Việt Nam (`Asia/Ho_Chi_Minh`). `day_of_week`: 1 = Thứ hai … 7 = Chủ nhật. |
| Số | Elo, tỷ lệ, điểm: `numeric`, làm tròn 2 chữ số (`HALF_UP`). Điểm thành phần và điểm tổng: 0–100. |
| Phân trang | Query `page` (từ 0), `size`. Kết quả: `{ "content": [...], "page", "size", "totalElements", "totalPages" }`. |
| Lỗi | `{ "code": "MATCH_STATE_INVALID", "message": "Câu tiếng Việt cho người dùng", "fieldErrors": { "field": "lý do" }, "timestamp": "..." }`. Mã HTTP: 400 (dữ liệu sai), 403 (không có quyền), 404 (không tìm thấy hoặc không được phép biết), 409 (sai trạng thái / trùng). |
| Ẩn danh tính | Tài khoản dữ liệu mẫu có email đuôi `@bwf.example`: không xuất hiện trong tìm đối tác, gợi ý, số liệu phân tích. |
| Không lộ dữ liệu | Người ngoài trận/booking gọi chi tiết → `404` (không phải 403), để không lộ sự tồn tại. |

### 0.1. Enum

| Enum | Giá trị |
|---|---|
| `MatchType` | `single`, `double`, `mixed_double` |
| `MatchStatus` | `scheduled` (đã tạo/chờ xác nhận), `completed` (đã chốt), `disputed` (đang tranh chấp), `cancelled` |
| `MatchDataSource` | `booking` (ghi từ booking — tính Elo), `manual` (nhập thủ công — không tính Elo), `seeded` (dữ liệu khởi tạo) |
| `PartnerRequestStatus` | `pending`, `accepted`, `rejected`, `cancelled`, `expired` |
| `ConnectionStatus` | `active`, `blocked`, `removed` |
| `PlayingStyle` | `attacking`, `balanced`, `defensive` |
| `PreferredPlayType` | `single`, `double`, `mixed` |
| `ScoringSource` | `ai`, `baseline` |
| `AiModelStatus` | `training`, `ready`, `active`, `failed`, `archived` |
| `AiModelType` | `catboost_ranker` (xếp hạng đối tác), `catboost_team_ranker` (chia đội), `baseline_ranker`, `double_team_ranker` |

---

## 1. Mô hình dữ liệu

> Chỉ liệt kê bảng thuộc Sprint 2. `users`, `bookings`, `booking_partners`, `venues` thuộc Sprint 1.

### 1.1. Hồ sơ dùng cho ghép cặp (tạo ở Sprint 1, đọc ở Sprint 2)

```
player_profiles(user_id PK→users, gender[male|female|other], date_of_birth, skill_level[beginner|intermediate|advanced|professional],
                skill_score, dominant_hand[left|right|both], playing_style[attacking|balanced|defensive],
                preferred_play_type[single|double|mixed], bio, created_at, updated_at)
player_availability_slots(id, user_id→users, day_of_week 1..7, start_time, end_time CHECK end>start)      -- tối đa 7, mỗi thứ 1 khung
player_preferred_locations(id, user_id→users, label, address, latitude, longitude, location geography(Point),
                           radius_km > 0 (mặc định 5, giao diện 1–30), is_default)                          -- tối đa 10
```

### 1.2. Trận đấu

```
matches(
  id uuid PK, booking_id →bookings NULL, venue_id →venues NULL, created_by →users,
  match_type    varchar NOT NULL  CHECK in (single,double,mixed_double),
  scheduled_at  timestamptz,                      -- giờ thi đấu (từ booking: giờ bắt đầu booking)
  status        varchar NOT NULL DEFAULT 'scheduled' CHECK in (scheduled,completed,disputed,cancelled),
  data_source   varchar NOT NULL DEFAULT 'manual' CHECK in (booking,manual,seeded),
  excluded_from_rating boolean NOT NULL DEFAULT false,
  exclusion_reason text   CHECK (excluded_from_rating OR exclusion_reason IS NULL),
                          -- 'MANUAL_MATCH_NOT_RATED' | 'PAIR_LIMIT_20_IN_7_DAYS'
  created_at, updated_at)
  -- Mỗi booking tối đa 1 trận chưa huỷ (kiểm tra ở service, có khoá chống ghi đồng thời).

match_players(id, match_id →matches, user_id →users, team_no 1|2, position_no,
              joined_status DEFAULT 'invited', result_confirmed_at, result_disputed_at,
              UNIQUE(match_id,user_id), CHECK(result_confirmed_at IS NULL OR result_disputed_at IS NULL))

match_games(id, match_id, game_no 1..3, team1_score, team2_score, UNIQUE(match_id,game_no),
            CHECK tỷ số đúng luật — xem §3.3)

match_results(match_id PK, winning_team 1|2, recorded_by →users, confirmed_at NULL=chưa chốt, note text)
            -- note = lý do báo sai gần nhất (hiện cho các bên khi tranh chấp)
```

### 1.3. Thống kê và Elo

```
player_statistics(
  user_id PK, total_matches, total_wins, total_losses ≥0,
  win_rate 0..100 (thô), smoothed_win_rate 0..100 DEFAULT 50,
  rating_score ≥100 DEFAULT 1000,
  current_win_streak, longest_win_streak (≥ current),
  total_games_won, total_games_lost, avg_points_scored, avg_points_conceded,
  match_type_statistics jsonb  -- {"single":{"totalMatches","totalWins","totalLosses","winRate"},"double":{...},"mixed_double":{...}}
  last_played_at, updated_at)

player_rating_history(id, user_id, match_id, old_rating, new_rating, change_amount, reason='ELO_CONFIRMED_MATCH', created_at)
  -- created_at = thời điểm trận được chốt. Đúng 1 dòng / (người, trận).
```

### 1.4. Ghép cặp

```
partner_requests(id, requester_id, receiver_id CHECK requester≠receiver, message text NOT NULL (≤500),
                 status DEFAULT 'pending' CHECK in (pending,accepted,rejected,cancelled,expired), responded_at, created_at)
                 -- expiresAt = created_at + 60 phút (tính, không lưu)

player_connections(id, user_id, partner_id CHECK user≠partner, source_request_id →partner_requests,
                   status DEFAULT 'active' CHECK in (active,blocked,removed),
                   removed_at, removed_by →users, removal_reason varchar(300),
                   CHECK(status<>'removed' OR (removed_at NOT NULL AND removal_reason NOT NULL)),
                   UNIQUE(user_id, partner_id), created_at)
                   -- Lưu 2 chiều: (A,B) và (B,A). Huỷ kết nối = cả 2 dòng 'removed'; kết nối lại = bật lại 2 dòng cũ.

partner_search_lists(id, requester_id, model_id NULL, scoring_source ai|baseline, fallback_reason,
                     payload_json jsonb (toàn bộ danh sách đã xếp), created_at, expires_at = created_at + 10 phút)
                     -- Giữ thứ tự cố định khi chuyển trang trong cùng một lần tìm.

partner_suggestions(id, user_id, suggested_user_id, model_id NULL, search_id →partner_search_lists,
                    skill_score, location_score, time_score, style_score, total_score,
                    confidence_score 0..1 NULL, scoring_source ai|baseline (ai ⇒ model_id NOT NULL),
                    rank_no ≥1, reason_json jsonb (mã lý do), status DEFAULT 'active', created_at,
                    UNIQUE(user_id, suggested_user_id, created_at))
                    -- 1 dòng cho mỗi ứng viên của mỗi trang người chơi đã xem.

matching_runs(id, run_type partner_search|double_team, user_id, model_id, scoring_source, result_count, duration_ms,
              status success|failed, error_message, params_json (gồm fallbackReason), created_at)
```

### 1.5. Model AI

```
ai_models(id, model_type, model_version, status DEFAULT 'training' CHECK in (training,ready,active,failed,archived),
          parameters_json, metrics_json (gồm metric baseline), feature_schema_json, artifact_path, artifact_checksum (SHA-256),
          training_started_at, trained_at, activated_at (active ⇒ NOT NULL), UNIQUE(model_type, model_version))
          -- Tối đa 1 bản 'active' cho mỗi model_type.
```

### 1.6. Đánh giá đối tác

```
partner_reviews(id, reviewer_id, reviewed_user_id CHECK reviewer≠reviewed, match_id →matches,
                rating 1..5, comment text (≤1000), status DEFAULT 'visible' CHECK in (visible,hidden,reported), created_at)
                -- Duy nhất (reviewer, reviewed, match) — kiểm tra ở service.
```

---

## 2. Dữ liệu thi đấu, Elo, phong độ

### 2.1. Nguồn dữ liệu

- **Từ booking** (`data_source=booking`): tạo từ booking `completed` mà người tạo là người đặt hoặc người chơi cùng đã `accepted`. **Tính Elo.**
- **Thủ công** (`manual`): `excluded_from_rating=true`, `exclusion_reason='MANUAL_MATCH_NOT_RATED'`. Chỉ lưu lịch sử.
- **Khởi tạo** (`seeded`): dữ liệu BWF đã chuẩn hoá; người chơi mẫu được sinh đủ hồ sơ (1 khu vực ghim toạ độ trong 6 quận, bán kính 3–10 km, 2–4 khung rảnh/tuần, phong cách, hình thức ưa thích) theo hạt giống cố định.
- Booking hoàn thành **không** tự tạo trận. Hệ thống gửi thông báo `booking_completed` ("Buổi chơi đã xong") và đưa booking vào danh sách gợi ý ghi trận (§5.2).

### 2.2. Làm sạch dữ liệu (chạy khi trận được chốt và trong đối soát đêm)

Áp dụng cho trận `completed` có `match_results.confirmed_at`, xét theo thứ tự `(scheduled_at, created_at)` tăng dần:

1. `data_source=manual` → loại khỏi Elo (`MANUAL_MATCH_NOT_RATED`).
2. Thiếu `scheduled_at` hoặc `created_at` → giữ nguyên (không đếm vào giới hạn cặp).
3. **Giới hạn cặp**: với mỗi cặp *(người đội 1, người đội 2)* (không phân biệt thứ tự), đếm số trận **trước đó** cùng cặp đối đầu, **đang được tính Elo**, có `scheduled_at` trong `[scheduled_at − 7 ngày, scheduled_at)` (hoặc cùng `scheduled_at` nhưng `created_at` nhỏ hơn). Nếu bất kỳ cặp nào đếm được **≥ 20** → loại trận (`PAIR_LIMIT_20_IN_7_DAYS`).
4. Trận được tính Elo thì ghi nhận vào bộ đếm của các cặp.

> Đối soát đêm xoá cờ `PAIR_LIMIT…` cũ rồi chạy lại từ đầu, tính trong bộ nhớ, ghi theo lô (~6.000 trận chạy dưới 1 giây).

### 2.3. Elo

```
Hằng số: KHỞI_ĐIỂM = 1000, SÀN = 100, K_NGƯỜI_MỚI = 40, K_KINH_NGHIỆM = 16, NGƯỠNG = 30 trận
Điểm đội  R_team = trung bình rating của các thành viên
Kỳ vọng   E1 = 1 / (1 + 10^((R2 − R1) / 400))        (làm tròn 8 chữ số)
Thực tế   S1 = 1 nếu đội 1 thắng, ngược lại 0;  S2 = 1 − S1
K đội     = trung bình K của các thành viên; K người = 16 nếu số trận đã tính Elo trước trận này > 30, ngược lại 40
Delta đội Δ1 = round2(K1 × (S1 − E1)),  Δ2 = round2(K2 × (S2 − (1 − E1)))
Mỗi người new = max(SÀN, round2(old + Δ_đội)); lưu player_rating_history(old, new, change = new − old)
```

- Chỉ áp dụng cho trận `completed` và **không** `excluded_from_rating`, khi trận vừa được chốt. Mỗi (người, trận) đúng một dòng lịch sử (đã có thì bỏ qua).
- **Đối soát đêm**: xoá toàn bộ lịch sử, đặt mọi rating về 1000, áp dụng lại theo thứ tự `(scheduled_at, created_at)`, đếm số trận đã tính bằng bộ đếm trong bộ nhớ. Kết quả phải **trùng khớp** việc áp dụng tuần tự từng trận.
- **Tạm tính**: người có < 5 trận hợp lệ → `isProvisional=true`.

**Nhãn trình độ (theo Elo đo được)**:

| Elo | Nhãn |
|---|---|
| < 900 | Mới bắt đầu |
| 900 – < 1100 | Cơ bản |
| 1100 – < 1300 | Khá |
| 1300 – < 1500 | Tốt |
| ≥ 1500 | Nâng cao |

### 2.4. Thống kê

Tính lại cho từng người trong trận ngay khi trận được chốt (chỉ trận `completed` không bị loại):

```
total_matches, total_wins, total_losses
win_rate (thô)        = round2(wins / matches × 100)            (0 khi chưa có trận)
smoothed_win_rate     = round2((wins + 2.5) / (matches + 5) × 100)   -- 0 trận → 50; thắng 2/2 → 64,29
current_win_streak    = số trận thắng liên tiếp tính từ trận mới nhất; longest_win_streak = max lịch sử
total_games_won/lost  = tổng set thắng/thua; avg_points_scored/conceded = điểm trung bình mỗi trận
match_type_statistics = các con số trên tách theo single / double / mixed_double
last_played_at        = scheduled_at của trận mới nhất
```

Đặc trưng kỹ năng bổ sung (dùng cho AI, hiển thị ở trang Phong độ): `averagePointDifference` (chênh điểm TB/trận), `performanceConsistency` (độ lệch phong độ), `dataRecencyDays` (số ngày từ trận gần nhất). Thiếu dữ liệu → `null`, **không** điền trung bình.

### 2.5. API

**`GET /api/v1/players/me/performance`** — trang Phong độ.

```json
{
  "summary":  { "ratingScore": 1000.00, "ratingLabel": "Cơ bản", "isProvisional": true, "totalMatches": 0, "totalWins": 0,
                "totalLosses": 0, "rawWinRate": 0, "smoothedWinRate": 50.00, "currentWinStreak": 0, "longestWinStreak": 0,
                "lastPlayedAt": null },
  "scoring":  { "averagePointsScored": null, "averagePointsConceded": null, "averagePointDifference": null,
                "totalGamesWon": 0, "totalGamesLost": 0 },
  "matchTypes": { "single": {"totalMatches":0,"totalWins":0,"totalLosses":0,"winRate":0}, "double": {...}, "mixedDouble": {...} },
  "features": { "skillScore": 1000.00, "smoothedWinRate": 50.00, "totalMatches": 0, "averagePointDifference": null,
                "performanceConsistency": null, "dataRecencyDays": null },
  "dataQuality": { "trainingEligible": false, "minimumTrainingMatches": 3, "excludedMatches": 0 }
}
```

- Không phải vai trò người chơi → `403 FORBIDDEN` "Chỉ tài khoản người chơi mới xem được hiệu suất thi đấu."

**`GET /api/v1/players/me/rating-history?page&size`** (mặc định 20) — các dòng `{ id, matchId, oldRating, newRating, changeAmount, createdAt }`, mới nhất trước. Biểu đồ 90 ngày lọc theo `createdAt`.

### 2.6. Màn hình `/performance`

| Khu vực | Nội dung |
|---|---|
| Đầu trang | "Phong độ của {tên}", Elo lớn, nhãn trình độ, thẻ "Tạm tính · dưới 5 trận" khi `isProvisional`. |
| Thẻ tổng | Tỷ lệ thắng thô kèm "x/y trận thắng"; tỷ lệ đã điều chỉnh theo số trận; số trận hợp lệ; trận gần nhất. |
| Chất lượng dữ liệu | "Đủ dữ liệu để gợi ý đối tác chính xác" khi `trainingEligible`, ngược lại "Đang trong giai đoạn thu thập dữ liệu — cần tối thiểu 3 trận hợp lệ". Số trận không được tính Elo và lý do. |
| Biểu đồ | Elo 90 ngày gần nhất; nhãn tổng thay đổi `+/−x điểm`. |
| Chỉ số kỹ năng | 6 ô: Elo, tỷ lệ thắng đã điều chỉnh, số trận, chênh điểm TB, độ lệch phong độ, độ mới dữ liệu (null → "Chưa đủ dữ liệu"). |
| Quy tắc Elo | "Khởi điểm 1000, sàn 100. Người mới biến động nhanh; sau 30 trận hệ số giảm để điểm ổn định hơn." |
| Trống | `totalMatches = 0` → chỉ hiện "Chưa có dữ liệu thi đấu" + nút "Ghi kết quả trận đấu" (→ `/matches/new`), không vẽ biểu đồ. |

Khách mở trang → lời nhắc "Đăng nhập để xem phong độ" (đăng nhập xong quay lại).

---

## 3. Trận đấu

### 3.1. Máy trạng thái

```
             tạo trận
                │
                ▼
          ┌─ scheduled ◀───────────── người tạo sửa tỷ số (khi disputed) ──┐
          │   │  (chưa có tỷ số / đã có tỷ số, chờ xác nhận)               │
 huỷ/rút ─┤   │ đủ xác nhận (mỗi đội ≥1) hoặc 72h không ai báo sai         │
          │   ▼                                                            │
          │ completed ── (Elo, thống kê, đánh giá đối tác mở)               │
          │                                                                │
          ├── báo sai (người không tạo, chưa xác nhận) ──▶ disputed ───────┘
          │                                                  │ quá 7 ngày kể từ lần báo sai sớm nhất
          ▼                                                  ▼
      cancelled ◀──────────────────────────────────── cancelled (tự huỷ)
```

### 3.2. Tạo trận — `POST /api/v1/matches`

```json
// request
{ "bookingId": "uuid|null", "venueId": "uuid|null", "matchType": "single|double|mixed_double",
  "scheduledAt": "2026-12-01T11:00:00Z|null",
  "team1UserIds": ["uuid", ...], "team2UserIds": ["uuid", ...] }
// 201 → MatchResponse (§3.6)
```

Kiểm tra theo thứ tự:

| # | Điều kiện | Lỗi |
|---|---|---|
| 1 | `matchType` bắt buộc; `team1UserIds`, `team2UserIds` không rỗng, mỗi đội ≤ 2; `scheduledAt` không ở tương lai | 400 `VALIDATION_FAILED` |
| 2 | Người tạo tồn tại và đang hoạt động | 404 / 403 "Tài khoản không hoạt động." |
| 3 | Có `bookingId`: booking tồn tại; người tạo là **người đặt** hoặc **người chơi cùng đã accepted** | 404 "Không tìm thấy booking." |
| 4 | Booking `status = completed` | 409 `MATCH_STATE_INVALID` "Chỉ booking đã hoàn thành mới có thể ghi kết quả." |
| 5 | Booking chưa có trận khác `status ≠ cancelled` (khoá chống ghi đồng thời) | 409 `MATCH_ALREADY_RECORDED` "Booking này đã được ghi nhận thành trận đấu." |
| 6 | Không `bookingId`: `scheduledAt` bắt buộc | 400 "Cần nhập thời gian trận đấu." |
| 7 | `venueId` (nếu có) tồn tại và đang hoạt động | 404 "Không tìm thấy sân." / 400 "Sân không hoạt động." |
| 8 | Số người: `single` 1–1, `double`/`mixed_double` 2–2 | 400 `MATCH_PLAYERS_INVALID` "Đánh đơn phải đúng 1 người mỗi đội." / "Đánh đôi phải đúng 2 người mỗi đội." |
| 9 | Không ai ở cả hai đội, không trùng người | 400 `MATCH_PLAYERS_INVALID` "Một người không thể xuất hiện ở cả hai đội." |
| 10 | Người tạo có trong trận | 403 "Người tạo bắt buộc phải tham gia trận đấu." |
| 11 | Mọi người chơi tồn tại, đang hoạt động, vai trò người chơi | 400 `MATCH_PLAYERS_INVALID` |
| 12 | Có `bookingId`: mỗi người ≠ người tạo phải là **người đặt**, **người chơi cùng chưa declined** của booking, hoặc **đối tác active** của người tạo | 400 "Trận ghi từ booking chỉ gồm người chơi cùng trong booking hoặc đối tác đã kết nối với bạn." (`fieldErrors.players` liệt kê id) |

Kết quả:

- `data_source = booking` (có booking) hoặc `manual`.
- `scheduled_at` = giờ bắt đầu booking (có booking) hoặc giá trị gửi lên.
- `venue_id` = sân của booking hoặc giá trị gửi lên.
- `status = scheduled`; trận `manual` → `excluded_from_rating = true`.
- Gửi `match_scheduled` "Bạn được ghi vào một trận đấu" cho mọi người trừ người tạo.

### 3.3. Ghi / sửa tỷ số — `PUT /api/v1/matches/{id}/result`

```json
{ "games": [ {"gameNo":1,"team1Score":21,"team2Score":18}, {"gameNo":2,"team1Score":19,"team2Score":21},
             {"gameNo":3,"team1Score":21,"team2Score":16} ] }   // 2..3 phần tử, điểm 0..30
```

- Chỉ **người tạo** → 403 "Chỉ người tạo trận mới được thực hiện thao tác này."
- `status ∈ {scheduled, disputed}`; `completed`/`cancelled` → 409 "Trận đã kết thúc nên không sửa được tỷ số."
- `scheduled_at` không ở tương lai → 400 "Chỉ ghi kết quả sau khi trận đã diễn ra."

**Luật tỷ số** (kiểm tra tuần tự, lỗi `400 MATCH_SCORE_INVALID`):

1. `gameNo` liên tục 1, 2, (3) → "Số set phải liên tục, bắt đầu từ 1."
2. Mỗi set hợp lệ khi `max=21 ∧ min≤19` **hoặc** `22≤max≤29 ∧ |a−b|=2` **hoặc** `max=30 ∧ min=29`.
   Sai → "Set {n}: tỷ số {a}-{b} không đúng luật cầu lông. Set thắng 21 khi đối thủ tối đa 19 điểm; từ 20-20 phải hơn 2 điểm (vd 22-20, 25-23); 29-29 thì bên được 30 thắng."
3. Đúng một đội thắng 2 set → "Trận đấu phải có một đội thắng đủ hai set."
4. 3 set mà một đội đã thắng 2 set đầu → "Không được nhập set thứ ba khi một đội đã thắng hai set liên tiếp."

Kết quả:

- Thay toàn bộ `match_games`; `winning_team` **suy ra từ tỷ số**.
- `recorded_by` = người tạo; `confirmed_at = null`; `note = null`.
- Người tạo `result_confirmed_at = now`; mọi người khác `result_confirmed_at = null`, `result_disputed_at = null`.
- `status = scheduled`.
- Thông báo `match_scheduled` "Kết quả trận đấu cần bạn xác nhận" cho người khác.

### 3.4. Xác nhận, báo sai, rút, huỷ

| API | Ai | Điều kiện | Kết quả | Lỗi |
|---|---|---|---|---|
| `POST /matches/{id}/confirm` | Người trong trận | `status=scheduled` ∧ đã có tỷ số | Đặt `result_confirmed_at` (nếu chưa). Nếu **mỗi đội có ≥1 người xác nhận** → chốt (§3.5). | 409 "Trận này không ở trạng thái chờ xác nhận." |
| `POST /matches/{id}/dispute` `{reason ≤500, bắt buộc}` | Người trong trận, **không phải người tạo**, **chưa xác nhận** | `status=scheduled` ∧ đã có tỷ số | `status=disputed`; người đó `result_disputed_at=now`, `result_confirmed_at=null`; `match_results.note=reason`. Thông báo "Kết quả trận bị báo sai" (kèm lý do, hướng dẫn sửa, hạn 7 ngày) cho người khác. | 409 "Trận này không còn nhận báo sai." / "Bạn là người ghi tỷ số; hãy sửa tỷ số thay vì báo sai." / "Bạn đã xác nhận kết quả này nên không báo sai được nữa." |
| `POST /matches/{id}/withdraw` → 204 | Người trong trận **không phải người tạo** | `status ∉ {completed, cancelled}` | `status=cancelled`; thông báo "Người chơi không tham gia trận" (kèm tên) cho người tạo. | 409 "Người tạo trận hãy dùng chức năng hủy trận." / "Trận đã chốt hoặc đã hủy nên không rút khỏi trận được." |
| `DELETE /matches/{id}` | **Người tạo** | `status ∉ {completed, cancelled}` | `status=cancelled`; thông báo "Trận đấu đã bị hủy". | 403 / 409 "Trận đã xác nhận hoặc đã hủy nên không hủy lại được." |

Người ngoài trận gọi bất kỳ API nào → 404 "Không tìm thấy trận đấu."

### 3.5. Chốt kết quả và tác vụ tự động

**Chốt** (`complete`):

1. `status=completed`, `match_results.confirmed_at=now`.
2. Làm sạch (§2.2) → thống kê (§2.4) → Elo (§2.3) → đặc trưng.
3. Thông báo "Kết quả trận đã được chốt" cho mọi người, kèm mức Elo thay đổi của **chính người nhận** (trận không tính Elo thì ghi rõ).
4. Kiểm tra voucher vừa đủ điều kiện (Sprint 3).

| Tác vụ | Lịch | Điều kiện | Hành động |
|---|---|---|---|
| Tự xác nhận | Định kỳ | `scheduled`, có tỷ số, tỷ số ghi ≥ **72 giờ** trước, **không ai đang báo sai** | Đánh dấu mọi người đã xác nhận, chốt; `note`="Tự động xác nhận sau 72 giờ không có báo sai." |
| Nhắc xác nhận | Định kỳ | Trận sắp tới mốc tự xác nhận, người chưa xác nhận | `match_reminder` "Nhắc xác nhận kết quả trận đấu" — mỗi mốc gửi **một lần** mỗi người |
| Tự huỷ tranh chấp | Định kỳ | `disputed` ∧ lần báo sai sớm nhất ≥ **7 ngày** | `cancelled`; thông báo "Trận đấu đã tự hủy" cho mọi người |
| Đối soát | Hằng đêm | — | Làm sạch → thống kê → Elo → đặc trưng, toàn bộ; ghi log thời gian từng bước |

### 3.6. Đọc trận

**`GET /api/v1/matches/{id}`** → `MatchResponse`:

```json
{ "id","bookingId","matchType","status","dataSource","scheduledAt",
  "venue": {"id","name","address"} | null,
  "team1": [ {"id","fullName","avatarUrl","confirmed":true,"disputed":false,"reviewedByCurrentUser":false} ],
  "team2": [ ... ],
  "games": [ {"gameNo":1,"team1Score":21,"team2Score":18} ], "winningTeam": 1, "confirmedAt": null,
  "note": "lý do báo sai gần nhất | null",
  "currentUserCanRecordResult": bool,   // người tạo ∧ status∈{scheduled,disputed}
  "currentUserCanEdit": bool,           // = canRecordResult ∧ đã có tỷ số
  "currentUserCanCancel": bool,         // người tạo ∧ status∉{completed,cancelled}
  "currentUserCanConfirm": bool,        // scheduled ∧ có tỷ số ∧ mình chưa xác nhận
  "currentUserCanDispute": bool,        // scheduled ∧ có tỷ số ∧ không phải người tạo ∧ chưa xác nhận
  "currentUserCanWithdraw": bool,       // không phải người tạo ∧ status∉{completed,cancelled}
  "disputeExpiresAt": "ISO | null" }    // disputed: lần báo sai sớm nhất + 7 ngày
```

**`GET /api/v1/matches?state=all|pending|scheduled|completed|disputed|cancelled&page&size`** (mặc định `size=10`). Các trận có mình, mới nhất trước. Mỗi dòng `MatchHistoryResponse` gồm `ratingChange` (Elo thay đổi của mình ở trận này, null nếu không có) và `currentUserNeedsConfirmation`. `pending` = trận đang chờ chính mình xác nhận. Giá trị khác → 400 "Trạng thái lọc lịch sử không hợp lệ."

**`GET /api/v1/matches/participants?q&bookingId&page&size`** — người chọn được khi tạo trận:

- Có `bookingId`: chỉ gồm người đặt, người chơi cùng chưa declined, và đối tác active của người gọi (trừ chính người gọi).
- Không `bookingId`: mọi người chơi đang hoạt động (trừ tài khoản mẫu).
- `q` tìm theo tên, không phân biệt dấu.

**`GET /api/v1/matches/suggestions?page&size`** — booking `completed` trong **30 ngày** mà người gọi là người đặt hoặc người chơi cùng `accepted`, chưa có trận chưa huỷ:

```json
{ "bookingId","bookingCode","venueId","venueName","courtId","courtName","playedAt","durationMinutes",
  "partnerUserId","partnerName",                  // người đầu tiên trong mates (tương thích cũ)
  "mates": [ {"id","fullName"} ] }                 // người đặt (nếu người gọi không phải người đặt) + người chơi cùng chưa declined, trừ người gọi
```

### 3.7. Màn hình

**`/matches`** — tab theo `state`; thẻ trận: loại, đối thủ, tỷ số, kết quả Thắng/Thua, `±Elo`, nhãn "Chờ bạn xác nhận". Có số trận đang chờ mình. Nút "Ghi kết quả trận đấu".

**`/matches/new[?booking=id]`**:

1. **Nguồn trận**: hai nút "Từ booking" / "Nhập thủ công", dòng giải thích bên dưới:
   - Từ booking: "Trận ghi từ booking đã chơi xong trên Courtly: được tính Elo; người chơi là người trong booking và đối tác đã kết nối của bạn."
   - Thủ công: "Dùng cho trận chơi ngoài Courtly (sân khác, giao lưu): chỉ lưu vào lịch sử trận, không tính Elo; chọn được bất kỳ người chơi nào."
   - Từ booking: chọn booking trong `suggestions` (mặc định booking ở query). Thủ công: chọn sân (hoặc "Ngoài hệ thống") và ngày giờ đã chơi.
2. **Loại trận**: Đánh đơn / Đánh đôi / Đôi nam nữ. **Mặc định**: `mates.length = 1` → Đánh đơn; ngược lại Đánh đôi.
3. **Chia đội** (người tạo luôn ở đội 1, cố định):

| Tình huống | Hiển thị |
|---|---|
| Đơn ∧ `mates.length = 1` | Đối thủ = mates[0], ô chọn khoá + ghi chú "Người chơi cùng trong booking này. Nếu buổi chơi có 4 người, chọn Đánh đôi." |
| Đôi ∧ `mates.length = 3` | Ô "đồng đội" chỉ có 3 mates (mặc định mates[0]); đội đối phương = 2 người còn lại, khoá. Đổi đồng đội → đội đối phương tự đổi. |
| Còn lại | Ô chọn tự do từ `participants` |
| Không đủ người (từ booking) | Khung "chưa đủ người chơi" giải thích chỉ chọn người trong booking/đối tác đã kết nối + nút "Chuyển sang nhập thủ công". Thiếu cho trận đôi → gợi ý chọn Đánh đơn. |

4. Gửi → tạo trận → chuyển `/matches/{id}`.

**`/matches/{id}`**:

| Khu vực | Hiển thị khi |
|---|---|
| Bảng tỷ số, đội hình, trạng thái xác nhận từng người (✓ đã xác nhận, ⚠ báo sai, ⏱ chờ) | Luôn |
| **Khung tranh chấp** (đỏ): "Kết quả đang bị báo sai." + "Lý do: {note}" + bước tiếp theo + "Nếu chưa giải quyết, trận tự hủy (không tính Elo) lúc {disputeExpiresAt}." | `status=disputed` |
| Bước tiếp theo — người tạo | "Bạn là người ghi tỷ số: sửa lại tỷ số ở khung bên dưới rồi bấm 'Lưu kết quả trận đấu' để gửi lại cho đối thủ xác nhận. Nếu hai bên không thống nhất, bạn có thể hủy trận." |
| Bước tiếp theo — người khác | "Đang chờ người tạo trận sửa tỷ số. Khi tỷ số được gửi lại, bạn sẽ được báo để xác nhận lại." |
| **Ô nhập tỷ số** (2 hoặc 3 set, mặc định 21-18, 21-16) | `currentUserCanRecordResult`. Kiểm tra luật **ngay khi gõ**, hiện lỗi đầu tiên ("Set 1: tỷ số 22-18 không đúng luật cầu lông.", "Mỗi đội thắng một set: hãy chọn 3 set và nhập set quyết định.", "Một đội đã thắng hai set đầu nên không có set thứ ba, hãy chọn 2 set."), **khoá nút Lưu** khi sai; luôn hiện dòng luật. |
| "Kết quả chính xác" | `currentUserCanConfirm` |
| Ô lý do + "Báo kết quả sai" (nút khoá khi lý do rỗng) | `currentUserCanDispute` |
| "Bạn đã ghi tỷ số; đang chờ đối thủ xác nhận…" | Người tạo, chờ xác nhận |
| "Tôi không tham gia trận này" (hỏi xác nhận) | `currentUserCanWithdraw` |
| "Huỷ trận" | `currentUserCanCancel` |
| Đánh giá đối tác (§6) | `status=completed` |

Trang **tự tải lại ngầm** khi quay lại tab và mỗi 30 giây.

### 3.8. Tiêu chí kiểm thử (trận đấu)

- Trận từ booking với người lạ (không trong booking, không kết nối) → 400, không tạo trận, người lạ không nhận thông báo.
- Người chơi cùng `declined` không được đưa vào trận từ booking (trừ khi là đối tác active).
- Booking đã có trận chưa huỷ → 409; trận cũ bị huỷ thì tạo lại được.
- 22-18, 21-20, 31-29 bị từ chối với đúng câu báo set; 30-29, 22-20 hợp lệ.
- Người tạo: `canDispute=false`, gọi dispute → 409; đối thủ: `canDispute=true`.
- Đối thủ đã xác nhận rồi báo sai → 409.
- Báo sai → người tạo sửa tỷ số → `status=scheduled`, `disputeExpiresAt=null`, đối thủ `canConfirm=true`.
- Trận đôi: mỗi đội 1 người xác nhận là chốt; chỉ một đội xác nhận thì chưa chốt.
- 72 giờ không báo sai → tự chốt; đang báo sai → không tự chốt; tranh chấp 7 ngày → tự huỷ.
- Trận thủ công: chốt xong không có dòng `player_rating_history`.
- Đối soát đêm trên dữ liệu thật cho kết quả trùng tuần tự (rating từng người, số dòng lịch sử, cờ loại).

---

## 4. Model AI xếp hạng đối tác

### 4.1. Đặc trưng (schema `partner`, thứ tự cố định)

```
r_rating, c_rating, rating_gap, r_win_rate, c_win_rate, r_matches, c_matches, r_stability, c_stability,
r_recency_days, c_recency_days, r_avg_point_diff, c_avg_point_diff,
skill_similarity, location_score, time_score, style_score, distance_km, same_play_type, r_provisional, c_provisional
```

`r_` = người tìm, `c_` = ứng viên; `win_rate` = tỷ lệ đã điều chỉnh; `*_provisional` = 1 khi < 5 trận. Thiếu → `null` (NaN), không điền.

**Schema `team`** (chia đội): Elo trung bình hai đội, chênh Elo, tương thích từng cặp, độ ổn định, tỷ lệ thắng trung bình mỗi đội; mẫu huấn luyện đối xứng (đổi chỗ hai đội).

### 4.2. Nhãn và tập dữ liệu

- **Nhãn 0–4** cho cặp (người tìm, ứng viên) từ kết quả các lần hai người gặp nhau **sau** thời điểm T chụp đặc trưng (đặc trưng chỉ dùng trận **trước** T): trận sát (chênh điểm nhỏ, đủ 3 set) → cao; một chiều → thấp; chưa từng gặp (ứng viên hợp lệ) → 0, lấy mẫu có kiểm soát mỗi nhóm.
- Mỗi người tìm là một **nhóm xếp hạng**. Chia theo mốc thời gian: 70% huấn luyện / 15% kiểm định / 15% kiểm thử; nhóm kiểm thử không rò nhãn vào huấn luyện. Người < 3 trận không làm mẫu huấn luyện chính nhưng có trong tập đánh giá "người mới".
- Khi có ≥ 200 cặp có phản hồi thật (lời mời được chấp nhận và đã chơi/từ chối/bỏ qua) thì cộng vào nhãn ở lần huấn luyện sau.

### 4.3. Huấn luyện (dòng lệnh trong `ai-service/`)

- `uv run python -m train partner`: CatBoostRanker, hàm mất mát YetiRankPairwise theo nhóm, dừng sớm theo NDCG@10 trên tập kiểm định, `random_seed` cố định. Đọc DB bằng tài khoản chỉ-đọc.
- `uv run python -m train team`: CatBoostClassifier dự đoán P(đội 1 thắng).
- Đầu ra `artifacts/{modelVersion}/`: `model.cbm`, `metadata.json` (cấu hình, seed, schema, metric model **và** baseline, khoảng ngày, SHA-256), `feature_importance.json`. Không đưa lên git.

### 4.4. Đánh giá và điều kiện kích hoạt

- Xếp hạng: NDCG@K, Precision@K, Recall@K, K ∈ {3,5,10}; "phù hợp" = nhãn ≥ 2; tách đơn / đôi / người mới; khoảng tin cậy bootstrap; < 30 nhóm → "Chưa đủ dữ liệu".
- Chia đội: log-loss, Brier, tỷ lệ đoán đúng; tách đôi nam / đôi nữ / đôi nam nữ.
- **Baseline xếp hạng** = trung bình có trọng số của điểm thành phần, bỏ thành phần null và chia lại trọng số:
  `0,4·kỹ năng + 0,2·phong cách + 0,2·thời gian + 0,2·vị trí`. Baseline chia đội: chênh Elo trung bình.
- **Được kích hoạt** khi đủ cả: NDCG@10 ≥ baseline + 1 điểm %; không kém baseline ở nhóm người mới; 100% kết quả mẫu nằm trong tập đã lọc; dịch vụ AI nạp thử thành công và trả đúng `modelVersion` + checksum.

### 4.5. API quản trị (quyền `matching.manage`; xem: `matching.view`)

| API | Mô tả |
|---|---|
| `GET /api/v1/admin/ai-models` | Danh sách phiên bản: loại, phiên bản, trạng thái, metric so với baseline, điều kiện chưa đạt. |
| `POST /api/v1/admin/ai-models/import` `{modelVersion, modelType}` | Đọc `metadata.json` trong thư mục artifact (không nhận đường dẫn tuỳ ý), kiểm checksum → tạo `ai_models` trạng thái `ready`. Trùng `(type, version)` → 409. |
| `POST /api/v1/admin/ai-models/{id}/activate` | Kiểm điều kiện §4.4, gọi AI `/v1/models/load`; trong một giao dịch: bản cũ cùng loại → `archived`, bản này → `active`, `activated_at=now`. Ghi nhật ký. |
| `POST /api/v1/admin/ai-models/{id}/rollback` | Chỉ cho bản `archived` cùng loại; nạp lại và kích hoạt. Bản `failed` không kích hoạt được. |

Màn hình: tab "Model AI" ở `/admin/matching` — bảng phiên bản, metric cạnh baseline, nút Nhập / Kích hoạt / Quay lại (có hộp xác nhận), cảnh báo khi đang chạy baseline.

### 4.6. Dịch vụ AI (nội bộ)

- Chỉ lắng nghe `127.0.0.1`; mọi API (trừ `/health`) cần tiêu đề `X-Internal-Token` = biến `AI_SERVICE_TOKEN` (sai → 401). Thiếu token thì dịch vụ không khởi động.
- `GET /health` → `{ status, models: { partner: {modelVersion, checksum, loadedAt}, team: {...} } }`.
- `POST /v1/models/load` `{modelType: catboost_ranker|catboost_team_ranker, modelVersion: ^[A-Za-z0-9._-]{1,80}$, checksum}` → nạp artifact; sai schema → 409.
- `POST /v1/rank-partners` `{requesterId, candidates: [{userId, features: {tên: số|null}}]}` (1–200) → `{modelVersion, scoringSource:"ai", results: [{userId, totalScore 0..100, confidence 0..1, reasons: [mã]}], durationMs}`. Chưa nạp model → 503.
- `POST /v1/predict-balance` `{options: [{optionId, features}]}` (1–10) → xác suất thắng / độ cân bằng từng phương án.
- `reasons`: 3 đặc trưng đóng góp lớn nhất (SHAP) đổi thành mã lý do (§5.4).

### 4.7. Gọi AI từ backend và phương án dự phòng

- Timeout kết nối 500 ms, đọc 1.500 ms (`AI_SERVICE_TIMEOUT_MS`), **không thử lại** trong yêu cầu của người chơi. Gửi tối đa 200 ứng viên (quá thì lấy 200 người gần nhất về Elo rồi khoảng cách).
- **Dùng baseline** (`scoringSource=baseline`, ghi `fallbackReason`) khi: chưa có model `active`, timeout, lỗi kết nối, HTTP lỗi, số kết quả ≠ số ứng viên, có `userId` lạ, điểm ngoài 0–100 hoặc NaN.
- AI không bao giờ thêm/bỏ ứng viên: backend chỉ nhận điểm cho đúng tập đã lọc.
- Ứng viên **tạm tính** (< 5 trận): điểm AI bị chặn tối đa **70**.

---

## 5. Tìm và ghép cặp đối tác

### 5.1. Tìm đối tác — `GET /api/v1/partners/search`

**Query**:

| Tham số | Bắt buộc | Quy tắc | Lỗi |
|---|---|---|---|
| `preferredLocationId` | ✓ | Khu vực của chính người gọi, **đã ghim toạ độ** | 400 "Vui lòng chọn khu vực chơi" / 404 "Không tìm thấy khu vực chơi đã chọn." / 400 `PARTNER_LOCATION_REQUIRED` "Khu vực chơi chưa được ghim toạ độ." |
| `scheduledAt` | ✓ | ISO, ở tương lai | "Thời gian chơi phải ở tương lai" |
| `durationMinutes` | ✓ | 30–240, bội số 30; `scheduledAt + duration` cùng ngày (giờ VN) | "Thời lượng phải theo bước 30 phút" / "Khung giờ tìm kiếm phải nằm trong cùng một ngày." |
| `maxRatingDifference` | | 50–500, mặc định 200 | "Độ lệch Elo từ 50 đến 500" |
| `page`, `size` | | 0…, 1–100 (mặc định 0, 20) | |
| `listId` | | Id danh sách của lần tìm trước, còn hạn | |

Người gọi không phải người chơi → 403; tài khoản bị khoá → 403 `ACCOUNT_DISABLED`.

**Xử lý**:

1. Có `listId` hợp lệ của chính người gọi, chưa hết hạn (10 phút) → đọc `payload_json`, phân trang, **không xếp lại**.
2. Ngược lại, **lọc bắt buộc** (SQL, PostGIS):
   - Người chơi `active`, có vai trò player, không phải người gọi, không phải tài khoản mẫu.
   - Không có kết nối `active` với người gọi; không có lời mời `pending` theo **cả hai chiều**.
   - `|Elo ứng viên − Elo người gọi| ≤ maxRatingDifference`.
   - Ứng viên có ít nhất một khu vực ghim toạ độ mà khoảng cách tới khu vực người gọi ≤ **min(bán kính người gọi, bán kính khu vực đó)**. Lấy khu vực gần nhất.
   - Ứng viên có khung rảnh cùng thứ (theo `scheduledAt`) **phủ trọn** `[giờ bắt đầu, giờ kết thúc]`.
3. Tính điểm thành phần (§5.3), xếp hạng bằng AI hoặc baseline (§4.7), sắp giảm dần theo `totalScore`.
4. Lưu `partner_search_lists` (toàn bộ danh sách, hạn 10 phút), ghi `matching_runs`, ghi `partner_suggestions` cho các dòng của trang trả về (kèm `rank_no`, `search_id`).

**Dòng kết quả**:

```json
{ "userId","fullName","avatarUrl","playingStyle","preferredPlayType",
  "ratingScore":1180.50,"ratingLabel":"Khá","totalMatches":14,"provisional":false,
  "ratingGap":42.10,"skillSimilarity":88.10,"distanceKm":2.40,"locationCompatibility":76.00,
  "timeCompatibility":60.00,"styleCompatibility":80.00,"availableFrom":"18:00","availableUntil":"21:00",
  "totalScore":84.20,"confidence":0.72,"confidenceLabel":"Cao",
  "reasons":["Trình độ sát nhau","Gần khu vực chơi của bạn","Trùng khung giờ rảnh"],
  "scoringSource":"ai","sourceLabel":"Gợi ý bằng AI","listId":"uuid" }
```

### 5.2. Điều kiện vào trang tìm

Chưa có khu vực ghim toạ độ **hoặc** chưa có lịch rảnh → trang hiện hướng dẫn và nút tới `/profile/preferences` thay cho form tìm.

### 5.3. Công thức điểm thành phần (0–100, làm tròn 2 chữ số, chặn 0..100)

```
Kỹ năng   E = 1 / (1 + 10^((Elo_ứng_viên − Elo_người_tìm)/400));   skill = 100 × (1 − |2E − 1|)
          → Elo bằng nhau = 100; càng lệch càng thấp.
Vị trí    location = 100 × (1 − khoảng_cách_km / bán_kính_người_tìm)      (bán kính ≤ 0 → 0)
Thời gian Gộp lịch rảnh tuần của người tìm + khung đang tìm (gộp các khoảng chồng nhau trong từng thứ).
          time = 100 × (số phút ứng viên cũng rảnh trong các khoảng đó) / (tổng phút của người tìm)   (tổng 0 → 0)
Phong cách cùng phong cách = 100; một bên balanced = 80; attacking–defensive = 65; thiếu dữ liệu = 50
Tổng (baseline) = trung bình có trọng số (0,4 kỹ năng, 0,2 phong cách, 0,2 thời gian, 0,2 vị trí), bỏ thành phần null
```

### 5.4. Độ tin cậy và lý do

| `confidence` | `confidenceLabel` |
|---|---|
| Ứng viên tạm tính (< 5 trận) | "Chưa đủ dữ liệu" |
| ≥ 0,7 | "Cao" |
| ≥ 0,4 | "Trung bình" |
| < 0,4 | "Thấp" |
| null (baseline) | không hiện |

Mã lý do → câu hiển thị (tối đa 3):

| Mã | Câu | Baseline chọn khi |
|---|---|---|
| `SKILL_BALANCED` | Trình độ sát nhau | skill ≥ 70 |
| `NEAR_LOCATION` | Gần khu vực chơi của bạn | location ≥ 60 |
| `SAME_TIME` | Trùng khung giờ rảnh | time ≥ 60 |
| `STYLE_MATCH` | Phong cách chơi hợp nhau | style ≥ 80 |
| `SAME_PLAY_TYPE` | Cùng hình thức chơi | (chỉ từ AI) |
| `GOOD_FORM` | Phong độ tốt gần đây | (chỉ từ AI) |
| `EXPERIENCED` | Đã chơi nhiều trận | (chỉ từ AI) |

Baseline: lấy các thành phần đạt ngưỡng, sắp giảm dần theo điểm, tối đa 3. `sourceLabel`: `ai` → "Gợi ý bằng AI", `baseline` → "Gợi ý theo công thức".

### 5.5. Màn hình `/partners`

- **Form**: chọn khu vực (danh sách khu vực của mình, mặc định khu vực mặc định), ngày, giờ bắt đầu, thời lượng (bước 30'), độ lệch Elo (thanh trượt 50–500). Nút "Tìm đối tác".
- **Thẻ ứng viên**: ảnh/chữ cái đầu, tên, nhãn trình độ + Elo (+ "Tạm tính"), khoảng cách, khung rảnh trùng, **điểm phù hợp**, nhãn độ tin cậy, tối đa 3 lý do, nhãn nguồn. **Không** hiện phiên bản model, tên đặc trưng, trọng số.
- **Hành động**:
  - "Gửi lời mời" → hộp nhập lời nhắn (bắt buộc, ≤500).
  - "Đặt sân cùng" → thêm vào danh sách người chơi cùng (Sprint 1, tối đa 3), rồi đi chọn sân; nếu đã có người khác thì về `/partners/connections`.
- **Trạng thái**: đang tải; lỗi + Thử lại; không có ứng viên ("Chưa có người phù hợp — thử mở rộng độ lệch Elo hoặc đổi giờ"); phân trang giữ nguyên thứ tự (dùng `listId`).

---

## 6. Lời mời ghép cặp và đối tác

### 6.1. Máy trạng thái lời mời

```
pending ── người nhận chấp nhận ──▶ accepted (tạo/bật lại kết nối 2 chiều)
   │ ──── người nhận từ chối ─────▶ rejected
   │ ──── người gửi huỷ ──────────▶ cancelled
   └──── 60 phút không trả lời ───▶ expired   (tác vụ định kỳ; cũng kiểm tra khi thao tác)
```

### 6.2. API lời mời

| API | Ai | Quy tắc | Lỗi |
|---|---|---|---|
| `POST /api/v1/partner-requests` `{receiverId, message}` → 201 | Người chơi | `message` bắt buộc ≤500 (cắt khoảng trắng). Không gửi cho mình; người nhận tồn tại, đang hoạt động, là người chơi; chưa là đối tác active; giữa hai người chưa có lời mời `pending` (cả hai chiều). | 400 "Bạn không thể gửi yêu cầu ghép cặp cho chính mình." / 404 / 409 `PARTNER_ALREADY_CONNECTED` "Hai bạn đã là đối tác của nhau." / 409 `PARTNER_REQUEST_DUPLICATE` "Giữa hai bạn đã có một yêu cầu đang chờ xử lý." |
| `GET /api/v1/partner-requests/received?status=all\|pending\|…&page&size` | | Lời mời mình nhận, mới nhất trước | 400 "Trạng thái yêu cầu không hợp lệ." |
| `GET /api/v1/partner-requests/sent?status&page&size` | | Lời mời mình gửi | |
| `POST /api/v1/partner-requests/{id}/accept` | Người nhận | `pending` và chưa quá 60 phút | 403 "Chỉ người nhận mới có thể xử lý yêu cầu này." / 409 "Yêu cầu này không còn ở trạng thái chờ xử lý." / 409 "Yêu cầu ghép cặp này đã hết hạn." (đồng thời chuyển `expired`) |
| `POST /api/v1/partner-requests/{id}/reject` | Người nhận | như trên | như trên |
| `POST /api/v1/partner-requests/{id}/cancel` | Người gửi | `pending` | 403 "Chỉ người gửi mới có thể hủy yêu cầu này." / 409 "Yêu cầu này không còn ở trạng thái chờ hủy." |

**Phản hồi lời mời**: `{ id, requester{id,fullName,avatarUrl}, receiver{...}, message, status, respondedAt, createdAt, expiresAt }`.

**Chấp nhận** (một giao dịch):

1. `status=accepted`, `responded_at=now`.
2. Với cả hai chiều (A→B, B→A): nếu đã có dòng `player_connections` ở trạng thái `removed` → bật lại (`active`, xoá `removed_*`, gắn `source_request_id`); ngược lại tạo mới.
3. Vi phạm duy nhất (đã active) → 409 "Hai bạn đã là đối tác của nhau."

**Thông báo**:

| Sự kiện | Người nhận | Tiêu đề | Liên kết |
|---|---|---|---|
| Gửi | Người nhận | Lời mời ghép cặp mới — "{A} gửi lời mời ghép cặp cho bạn: “{lời nhắn rút gọn}”" | `/partners/requests` |
| Chấp nhận | Người gửi | Lời mời ghép cặp được chấp nhận — gợi ý đặt sân cùng | `/partners/connections` |
| Từ chối | Người gửi | Lời mời ghép cặp bị từ chối | `/partners/requests` |
| Hết hạn | Người gửi | Lời mời ghép cặp đã hết hạn | `/partners/requests` |

### 6.3. Đối tác — `GET /api/v1/partners/connections?page&size`

Kết nối `active` của mình, mới nhất trước: `{ connectionId, partnerId, fullName, avatarUrl, playingStyle, preferredPlayType, connectedAt, gender }`. Không phải người chơi hoặc bị khoá → 403 "Tài khoản của bạn không thể xem danh sách đối tác."

### 6.4. Huỷ kết nối — `POST /api/v1/partners/connections/{partnerId}/remove` `{reason}` → 204

- `reason` sau khi cắt khoảng trắng: 5–300 ký tự → sai: 400 "Vui lòng nhập lý do hủy kết nối (5 đến 300 ký tự)." (`fieldErrors.reason`).
- Phải có kết nối `active` (người gọi → partnerId) → không có: 404 "Không tìm thấy kết nối đối tác này."
- Cả hai dòng → `removed`, `removed_at=now`, `removed_by=người gọi`, `removal_reason`.
- Thông báo `partner_connection` "Đối tác đã hủy kết nối" cho người còn lại: "{A} đã hủy kết nối đối tác với bạn. Lý do: {lý do}. Bạn vẫn có thể tìm và gửi lời mời ghép cặp mới." (trong ứng dụng + email), liên kết `/partners/connections`.
- Sau khi huỷ: hai người lại thấy nhau trong tìm đối tác; trận từ booking không chọn được người kia (trừ khi họ ở trong booking).

### 6.5. Màn hình

**`/partners/requests`** — hai chiều "Đã nhận" / "Đã gửi", bộ lọc trạng thái (mặc định Đang chờ), thẻ lời mời (người, lời nhắn, thời điểm, hạn còn lại), nút Chấp nhận / Từ chối (đã nhận) hoặc Huỷ (đã gửi). Tự cập nhật ngầm.

**`/partners/connections`** — số đối tác đang hoạt động; thẻ đối tác (tên, ngày kết nối, phong cách, hình thức, "Xem đánh giá & nhận xét →"):

- **Nút đặt sân**:
  - Chưa chọn ai → "Đặt sân cùng {tên}" (chọn xong chuyển sang chọn sân).
  - Đã chọn ≥1 người → "Thêm {tên} vào lần đặt sân" (ở lại trang, hiện "Đã chọn chơi cùng B, C (2/3 người)" + nút "Chọn sân" hoặc "Quay lại xác nhận đặt sân").
  - Người đã chọn → "Đã chọn chơi cùng" (khoá). Đủ 3 → mọi nút khoá, hiện "đủ đánh đôi".
- **"Huỷ kết nối"** → hộp thoại: tiêu đề "Huỷ kết nối với {tên}?", giải thích hệ quả, ô lý do (≤300), nút "Giữ kết nối" / "Huỷ kết nối". Bấm xác nhận khi lý do < 5 ký tự → "Vui lòng nhập lý do (ít nhất 5 ký tự)." Thành công → thông báo "Đã hủy kết nối với {tên}. Người này đã được thông báo." và tải lại danh sách.
- Trống: "Bạn chưa có đối tác đã kết nối — Tìm người phù hợp và gửi lời mời để bắt đầu."

### 6.6. Tiêu chí kiểm thử

- Gửi trùng khi đã có lời mời chờ theo chiều ngược lại → 409.
- Lời mời > 60 phút: accept → 409 hết hạn, trạng thái thành `expired`.
- Chấp nhận tạo đúng 2 dòng kết nối; chấp nhận lại sau khi huỷ kết nối → bật lại 2 dòng cũ, không tạo dòng thứ 3, `removal_reason=null`.
- Huỷ kết nối: lý do rỗng/ngắn → 400; người lạ huỷ → 404; huỷ lần 2 → 404; người còn lại nhận đúng 1 thông báo có lý do; người huỷ không nhận.
- Sau huỷ: `GET /partners/connections` của cả hai = 0; người kia xuất hiện lại trong tìm đối tác.
- Tìm đối tác loại tài khoản mẫu, người đã kết nối, người có lời mời chờ, người ngoài bán kính/lịch/Elo.
- Chuyển trang với `listId` không đổi thứ tự dù model được kích hoạt giữa chừng.
- AI timeout → vẫn trả kết quả với `scoringSource=baseline`, `matching_runs.params_json.fallbackReason` có lý do.

---

## 7. Đánh giá đối tác

### 7.1. API

**`POST /api/v1/partner-reviews`** `{ matchId, reviewedUserId, rating 1..5, comment ≤1000 }` → 201

| Kiểm tra | Lỗi |
|---|---|
| Trận tồn tại | 404 "Không tìm thấy trận đấu." |
| Trận `completed` | 409 `MATCH_STATE_INVALID` "Chỉ có thể đánh giá sau khi kết quả trận đấu đã được xác nhận." |
| Người gọi ở trong trận | 403 `PARTNER_REVIEW_NOT_ALLOWED` "Chỉ người tham gia trận đấu mới được đánh giá." |
| Người được đánh giá ở trong trận | 400 "Người được đánh giá không tham gia trận đấu này." |
| Không tự đánh giá | 400 "Bạn không thể tự đánh giá chính mình." |
| Chưa đánh giá người này trong trận này | 409 `PARTNER_REVIEW_DUPLICATE` "Bạn đã đánh giá người chơi này trong trận đấu." |

Kết quả: `partner_reviews(status=visible)`; thông báo `review_received` "Bạn có đánh giá đối tác mới" cho người được đánh giá (liên kết tới trang đánh giá của họ).

**`GET /api/v1/players/{playerId}/partner-reviews?page&size`** →

```json
{ "player": {"id","fullName","avatarUrl"}, "averageRating": 4.50, "totalReviews": 12,
  "content": [ {"id","matchId","rating":5,"comment","reviewer":{"id","fullName","avatarUrl"},"createdAt"} ],
  "page","size","totalElements","totalPages" }
```

Chỉ tính và trả đánh giá `visible`. Không trả email/số điện thoại.

### 7.2. Màn hình

- **Trong `/matches/{id}`** (trận `completed`): mỗi người chơi khác chưa được mình đánh giá có một form (chọn sao, nhận xét). Đã đánh giá hết → "Bạn đã đánh giá tất cả người chơi khác trong trận này."
- **`/partners/{id}/reviews`**: điểm trung bình, tổng lượt, danh sách đánh giá (phân trang).
  - Trang của người khác: nút **"Báo cáo"** người chơi (lý do: xúc phạm, gian lận kết quả, không đến chơi, quấy rối, khác — "khác" bắt buộc mô tả).
  - Trang của mình: nút **"Báo cáo đánh giá"** trên từng đánh giá.
  - Xử lý báo cáo thuộc Sprint 3.
- Không tìm thấy người chơi → trang "Không tìm thấy người chơi" + nút Quay lại.

### 7.3. Tiêu chí kiểm thử

- Đánh giá trận chưa chốt → 409; người ngoài trận → 403; đánh giá trùng → 409; tự đánh giá → 400.
- Đánh giá bị ẩn không tính vào trung bình và không hiện.

---

## 8. Thông báo của Sprint 2 (tổng hợp)

| Loại (`type`) | Khi nào | Người nhận |
|---|---|---|
| `partner_request` | Có lời mời mới | Người nhận lời mời |
| `partner_request_response` | Lời mời được chấp nhận / bị từ chối | Người gửi |
| `partner_request_expired` | Lời mời hết hạn | Người gửi |
| `partner_connection` | Đối tác huỷ kết nối (kèm lý do) | Người còn lại |
| `booking_completed` | Booking xong — gợi ý ghi trận | Người đặt, người chơi cùng đã accepted |
| `match_scheduled` | Được ghi vào trận; tỷ số cần xác nhận; bị báo sai; trận bị huỷ / tự huỷ; người khác rút; kết quả được chốt (kèm Elo) | Những người liên quan trong trận |
| `match_reminder` | Sắp tự xác nhận mà mình chưa xác nhận | Người chưa xác nhận |
| `review_received` | Có đánh giá đối tác mới | Người được đánh giá |

Mỗi thông báo: trong ứng dụng + email (theo tuỳ chọn người dùng), kèm `route` mở đúng màn hình. Tất cả thuộc vai trò **người chơi** (chỉ hiện trong cài đặt thông báo của người chơi).

---

## 9. Ma trận quyền

| Chức năng | Khách | Người chơi | Quản trị viên | Hệ thống |
|---|:-:|:-:|:-:|:-:|
| Phong độ, lịch sử Elo của mình | lời nhắc đăng nhập | ● | | |
| Tạo trận, ghi tỷ số, xác nhận, báo sai, rút, huỷ | | ● (theo vai trong trận) | | |
| Tự xác nhận, tự huỷ, nhắc, đối soát đêm | | | | ● |
| Tìm đối tác, lời mời, kết nối, huỷ kết nối | | ● | | |
| Đánh giá đối tác, xem đánh giá, báo cáo | | ● | xử lý báo cáo (`report.handle`) | |
| Nhập, kích hoạt, quay lại model | | | ● (`matching.manage`) | |
| Xem phân tích ghép cặp | | | ● (`matching.view`) | |
