# Courtly — Mô tả nghiệp vụ tổng quan

> Tài liệu mô tả **hệ thống làm gì và theo quy tắc nào** dưới góc nhìn nghiệp vụ; không mô tả cách cài đặt.
> Chi tiết từng chức năng nằm ở ba tài liệu theo sprint:
>
> - [Sprint 1 — Hệ thống cốt lõi](01-sprint-1-he-thong-cot-loi.md): tài khoản, hồ sơ, tìm sân, đặt sân, thanh toán.
> - [Sprint 2 — Ghép cặp thông minh](02-sprint-2-ghep-cap-thong-minh.md): dữ liệu thi đấu, Elo, AI xếp hạng đối tác, ghép cặp, trận đấu.
> - [Sprint 3 — Quản lý, thông báo & tối ưu](03-sprint-3-quan-ly-thong-bao.md): chủ sân, quản trị, tài chính, thông báo, đánh giá, tranh chấp, voucher.
>
> Cập nhật: 03/12/2026.

---

## 1. Giới thiệu

**Courtly** là nền tảng đặt sân cầu lông và tìm bạn chơi tại **thành phố Đà Nẵng**. Hệ thống giải quyết ba nhu cầu:

1. **Người chơi** tìm sân phù hợp (vị trí, giá, giờ trống), gửi yêu cầu đặt sân và thanh toán trực tiếp cho chủ sân.
2. **Người chơi** tìm đối tác có trình độ, khu vực, lịch rảnh và phong cách tương hợp — xếp hạng bằng mô hình AI — rồi đặt sân chơi cùng và ghi kết quả trận để tích lũy Elo.
3. **Chủ sân** quản lý sân, lịch, yêu cầu đặt sân, thanh toán; **Courtly** thu hoa hồng trên mỗi booking hoàn thành và đối soát công nợ với chủ sân.

### 1.1. Phạm vi

| Hạng mục | Phạm vi |
|---|---|
| Địa lý | Chỉ Đà Nẵng: 6 quận nội thành (Hải Châu, Thanh Khê, Sơn Trà, Ngũ Hành Sơn, Liên Chiểu, Cẩm Lệ). Sân phải có toạ độ nằm trong thành phố. |
| Môn thể thao | Cầu lông: đánh đơn, đánh đôi, đôi nam nữ. |
| Chủ sân | Hệ thống phục vụ **một chủ sân đối tác** (một hộ kinh doanh), sở hữu nhiều sân. Tài khoản chủ sân do quản trị viên cấp. |
| Thanh toán | Người chơi trả **trực tiếp cho chủ sân** (chuyển khoản hoặc tiền mặt tại sân). Courtly không giữ tiền sân. |
| Nền tảng | Website (máy tính và điện thoại). Đăng nhập bằng email; đăng nhập bằng số điện thoại và Google đã tắt. |
| Ngôn ngữ, múi giờ, tiền tệ | Tiếng Việt; giờ Việt Nam (UTC+7); VNĐ, số nguyên đồng. |

---

## 2. Tác nhân và vai trò

| Vai trò | Ai | Làm được gì (tóm tắt) |
|---|---|---|
| **Khách** | Người chưa đăng nhập | Xem trang chủ, tìm sân, xem chi tiết sân, lịch trống, giá, đánh giá, ưu đãi công khai. Mọi thao tác cần tài khoản (đặt sân, tìm đối tác…) hiện lời nhắc đăng nhập đúng ngữ cảnh; đăng nhập xong quay lại đúng trang. |
| **Người chơi** | Tài khoản tự đăng ký, xác minh email | Hồ sơ và thiết lập chơi; đặt, huỷ, thanh toán sân; mời người chơi cùng; tìm và kết nối đối tác; ghi và xác nhận trận; xem Elo, phong độ; đánh giá sân, đánh giá đối tác; báo cáo đơn, báo cáo người chơi; dùng voucher. |
| **Chủ sân** | Tài khoản do quản trị viên cấp (duy nhất) | Hồ sơ doanh nghiệp, tài khoản nhận tiền; thêm và sửa sân, sân con, giá, giờ mở cửa, ảnh; khoá khung giờ; duyệt hoặc từ chối yêu cầu đặt sân; xác nhận thu tiền; hoàn tiền; giải trình báo cáo; xem doanh thu, công nợ hoa hồng, gửi thanh toán công nợ. |
| **Quản trị viên** | Nhân sự Courtly | Quản lý tài khoản, vai trò và quyền chi tiết; cấp và sửa tài khoản chủ sân; duyệt sân; cấu hình phí, ngưỡng hạn chế công nợ; đối soát, xác nhận thanh toán công nợ; xử lý báo cáo; phát hành voucher; quản lý model AI; xem thống kê. |
| **Hệ thống** | Tác vụ tự động | Hết hạn yêu cầu, hết hạn thanh toán, hoàn thành booking, nhắc lịch, tự xác nhận trận, tự xử báo cáo quá hạn, tự tạm ngưng sân, hạn chế chủ sân nợ quá hạn, đối soát Elo hằng đêm. |

Quyền của quản trị viên được chia nhỏ theo **quyền chi tiết** (ví dụ `user.manage`, `venue.approve`, `finance.commission.manage`, `report.handle`, `voucher.manage`, `matching.view`). Quản trị viên chỉ thấy và làm được chức năng thuộc quyền được cấp; thông báo dành cho quản trị viên cũng chỉ gửi tới người có quyền tương ứng.

---

## 3. Mô hình kinh doanh và dòng tiền

```
Người chơi ──(tiền sân, chuyển khoản / tiền mặt)──▶ Chủ sân
Chủ sân    ──(hoa hồng theo kỳ, chuyển khoản)─────▶ Courtly
Courtly    ──(phần giảm voucher, bù trừ công nợ)──▶ Chủ sân
```

- **Giá sân** do chủ sân đặt theo từng sân con, ngày trong tuần và khung giờ. Hệ thống tự tính giá, không nhận số tiền từ phía người chơi.
- **Phí nền tảng (hoa hồng)**: Courtly thu trên **booking hoàn thành**, theo chính sách phí đang áp dụng (phần trăm hoặc cố định mỗi booking; hiện cấu hình 10%). Mỗi khoản hoa hồng có **hạn thanh toán 7 ngày** kể từ khi ghi nhận.
- **Voucher**: Courtly chịu phần giảm. Người chơi trả số tiền sau giảm cho chủ sân; phần giảm được ghi là khoản **Courtly nợ chủ sân** và bù trừ vào công nợ hoa hồng.
- **Công nợ hoa hồng**: chủ sân gửi thông tin thanh toán (trả chung hoặc theo **kỳ đối soát** do quản trị viên chốt). Quản trị viên xác nhận hoặc từ chối. Trả dư thành **số dư trả trước**, tự trừ vào hoa hồng sau.
- **Hạn chế do công nợ quá hạn** (quản trị viên bật và đặt ngưỡng theo số tiền hoặc số ngày quá hạn):
  - Mức 1: chủ sân không nhận booking mới.
  - Mức 2: tạm ẩn sân khỏi tìm kiếm.
- **Hoàn tiền**: chủ sân hoàn trực tiếp cho người chơi (khi người chơi huỷ theo chính sách, hoặc theo kết luận báo cáo). Hoa hồng của phần đã hoàn được giảm hoặc hoàn lại tương ứng.
- **Thanh toán online qua cổng**: chưa có. Hướng dẫn thanh toán hiện thông tin tài khoản ngân hàng của chủ sân.

---

## 4. Các phân hệ chức năng

| Phân hệ | Nội dung chính | Sprint |
|---|---|---|
| Tài khoản & hồ sơ | Đăng ký (xác minh email bằng mã), đăng nhập, quên mật khẩu, hồ sơ, thiết lập chơi (trình độ, phong cách, hình thức, lịch rảnh, khu vực có toạ độ) | 1 |
| Tìm sân | Tìm theo tên, quận, bản đồ, khoảng cách, giá, giờ trống; chi tiết sân, ảnh, chỉ đường | 1 |
| Đặt sân & thanh toán | Chọn ngày giờ, tạo yêu cầu, chủ sân duyệt, thanh toán trực tiếp, xác nhận thu tiền, huỷ, quá hạn tự động | 1 |
| Dữ liệu thi đấu & Elo | Bộ dữ liệu trận (gồm dữ liệu BWF), làm sạch, đặc trưng kỹ năng, Elo, tỷ lệ thắng, phong độ | 2 |
| AI xếp hạng đối tác | Mô hình CatBoostRanker, công thức baseline dự phòng, quản lý phiên bản, dịch vụ suy luận | 2 |
| Ghép cặp đối tác | Tìm đối tác, lọc ứng viên, xếp hạng, gửi, chấp nhận, từ chối, huỷ lời mời; danh sách đối tác; huỷ kết nối | 2 |
| Trận đấu | Ghi trận (từ booking hoặc thủ công), xác nhận, báo sai, cập nhật Elo; đánh giá đối tác | 2 |
| Chủ sân | Hồ sơ, sân, sân con, giá, giờ mở cửa, lịch, khoá giờ, yêu cầu đặt sân, thanh toán, doanh thu, công nợ | 3 |
| Quản trị | Tài khoản, vai trò, quyền, chủ sân, duyệt sân, phí, đối soát, công nợ, báo cáo vi phạm, thống kê | 3 |
| Thông báo | Thông báo trong ứng dụng và email theo loại; nhắc lịch; tuỳ chọn nhận theo vai trò | 3 |
| Ghép đội đôi | Chọn 4 người, chia hai đội cân bằng, đề xuất phương án tối ưu | 3 |
| Phân tích ghép cặp | Độ chính xác gợi ý, so sánh model, lịch sử ghép cặp và chia đội | 3 |
| Đánh giá sân | Viết, sửa, xoá đánh giá; chủ sân trả lời; báo cáo, ẩn đánh giá | 3 |
| Báo cáo đơn & hoàn tiền | Người chơi báo cáo đơn, chủ sân giải trình, quản trị viên quyết định hoàn tiền, xử lý tự động | 3 |
| Voucher | Phát hành, điều kiện nhận, trang "Ưu đãi của tôi", áp dụng khi đặt sân | 3 |

---

## 5. Quy tắc nghiệp vụ xuyên suốt

### 5.1. Vòng đời booking

```
                         ┌── chủ sân từ chối ─────────────────▶ REJECTED
PENDING_OWNER_CONFIRMATION ── quá hạn duyệt ──────────────────▶ EXPIRED
        │ chủ sân chấp nhận
        ▼
AWAITING_PAYMENT ── quá 30 phút chưa báo đã trả / chưa chọn tiền mặt ──▶ EXPIRED
        │ chủ sân xác nhận đã thu tiền (hoặc giữ chỗ trả tiền mặt)
        ▼
CONFIRMED ── hết giờ chơi ──▶ COMPLETED (ghi nhận hoa hồng)
   (người chơi huỷ được ở các trạng thái trên theo chính sách ▶ CANCELLED)
```

| Quy tắc | Giá trị |
|---|---|
| Đặt trước tối đa | 60 ngày |
| Thời lượng | 60, 90 hoặc 120 phút, trong giờ mở cửa, không qua nửa đêm |
| Khung giờ quá sát giờ chơi | Không đặt được nếu còn dưới 15 phút |
| Hạn chủ sân duyệt | 30 phút, chỉ tính trong giờ mở cửa, và kết thúc chậm nhất 15 phút trước giờ chơi |
| Hạn thanh toán sau khi được duyệt | 30 phút để báo đã chuyển khoản hoặc chọn **trả tiền mặt tại sân** (giữ chỗ tới giờ chơi) |
| Huỷ booking đã trả tiền | Từ 24 giờ trước giờ chơi trở lên: hoàn 100%. Từ 2 đến 24 giờ: hoàn 50% (làm tròn xuống tới 1.000đ). Dưới 2 giờ: không huỷ được. |
| Người chơi cùng | Mời tối đa **3 người** (đánh đôi đủ 4). Mỗi người được báo và tự trả lời **Tham gia** hoặc **Không tham gia**. Tiền sân hiển thị chia đều cho người đặt và những người chưa từ chối; người đặt thanh toán cho chủ sân, mọi người tự chia với nhau. |
| Hoàn thành | Tự động khi hết giờ chơi; booking chưa được xác nhận thu tiền vẫn hoàn thành và chủ sân được nhắc. |

### 5.2. Trạng thái thanh toán

`awaiting_payment` → `payer_reported` (người chơi báo đã chuyển) hoặc giữ chỗ tiền mặt → `confirmed` (chủ sân xác nhận đã thu). Các trạng thái khác:

- `rejected`: chủ sân chưa nhận được tiền.
- `expired`: quá hạn.
- `disputed`: đang tranh chấp.
- `partially_refunded` / `refunded`: đã hoàn một phần hoặc toàn bộ.
- `cancelled`: booking bị huỷ trước khi trả.

### 5.3. Trận đấu và Elo

- **Elo khởi điểm 1.000**, sàn 100. Hệ số K = 40 với người có tối đa 30 trận, K = 16 sau đó. Trận đôi dùng Elo trung bình của hai thành viên.
- **Chỉ trận ghi từ booking đã hoàn thành mới được tính Elo**, và người chơi trong trận chỉ có thể là người trong booking hoặc đối tác đã kết nối của người ghi. Trận nhập thủ công (trận ngoài Courtly) chỉ lưu lịch sử, không tính Elo.
- **Chống cày điểm**: cùng một cặp đối thủ quá 20 trận tính Elo trong 7 ngày thì các trận sau bị loại khỏi Elo.
- **Xác nhận kết quả**: người ghi tỷ số mặc nhiên đã xác nhận. Người còn lại xác nhận hoặc báo sai (kèm lý do). Không ai báo sai trong 72 giờ thì kết quả tự xác nhận.
- **Báo sai**: trận chuyển sang **tranh chấp**. Người ghi sửa tỷ số để gửi lại; quá 7 ngày chưa thống nhất thì trận tự huỷ, không tính Elo.
- **Luật tỷ số**: thắng 21 khi đối thủ tối đa 19; từ 20-20 phải hơn 2 điểm; 29-29 thì ai được 30 thắng. Thắng 2 set; set 3 chỉ có khi hoà 1-1.
- Đối soát Elo và chất lượng dữ liệu chạy lại toàn bộ hằng đêm.

### 5.4. Ghép cặp

- Muốn tìm đối tác, người chơi phải có **khu vực chơi đã ghim toạ độ** và **lịch rảnh**.
- Ứng viên được lọc theo khoảng cách, giao lịch rảnh, độ lệch Elo, rồi xếp hạng bằng **model AI** (CatBoostRanker). Khi model không sẵn sàng, hệ thống dùng **công thức baseline**.
- **Lời mời ghép cặp** hết hạn sau 60 phút nếu không được trả lời. Chấp nhận thì hai người thành **đối tác đã kết nối**.
- **Huỷ kết nối** phải kèm lý do; người còn lại được báo. Sau đó hai người có thể ghép cặp lại.

### 5.5. Đánh giá, báo cáo, tranh chấp

| Quy tắc | Giá trị |
|---|---|
| Đánh giá sân | Chỉ người đặt của booking hoàn thành; trong 7 ngày. Không sửa hoặc xoá được khi đánh giá đang bị báo cáo hoặc đã bị ẩn. |
| Đánh giá đối tác | Sau trận đã xác nhận; mỗi người đánh giá mỗi người chơi khác một lần cho mỗi trận. |
| Báo cáo đơn đặt sân | Đơn đã xác nhận hoặc đã hoàn thành; trong 7 ngày kể từ giờ kết thúc; có thể yêu cầu hoàn tiền và đính kèm ảnh. |
| Chủ sân giải trình | Trong 48 giờ. Quá hạn thì hệ thống tự xử thua chủ sân. |
| Quyết định | Quản trị viên chọn hoàn toàn phần, hoàn một nửa, hoặc bác bỏ. Hoa hồng của booking tranh chấp được tạm hoãn tới khi có kết luận. |
| Tự tạm ngưng sân | Sân bị xử thua từ 3 báo cáo trong 90 ngày thì tự tạm ngưng; quản trị viên bật lại kèm ghi chú. |
| Hoàn tiền trực tiếp | Chủ sân báo đã hoàn kèm chứng từ. Người chơi xác nhận hoặc khiếu nại. Sau 7 ngày không phản hồi thì tự xác nhận. |
| Báo cáo người chơi | Lý do theo danh mục (xúc phạm, gian lận kết quả, không đến chơi, quấy rối, khác có mô tả). Không tự báo cáo mình. Mỗi đối tượng chỉ có một báo cáo đang chờ. |

### 5.6. Thông báo

- Mỗi sự kiện nghiệp vụ gửi thông báo **trong ứng dụng** và **email** tới đúng người liên quan, kèm liên kết mở đúng màn hình.
- Người dùng tắt hoặc bật được theo từng loại. Trang cài đặt chỉ liệt kê loại mà vai trò của họ có thể nhận.
- Một số loại **bắt buộc**, không tắt được kênh trong ứng dụng: yêu cầu đặt sân mới (chủ sân), hạn chế công nợ, kết luận báo cáo, hoàn tiền trực tiếp, hoa hồng quay lại công nợ, sân bị tạm ngưng, thông tin tài khoản bị quản trị viên sửa.
- Nhắc nhở (giờ chơi, hạn duyệt, hạn giải trình, hoa hồng sắp đến hạn hoặc quá hạn) chỉ gửi một lần cho mỗi mốc.

### 5.7. Quy tắc chung

- **Bảo toàn dữ liệu**: không xoá cứng dữ liệu nghiệp vụ. Huỷ, ẩn, ngừng dùng trạng thái; quy tắc giá cũ giữ làm lịch sử.
- **Nhật ký kiểm toán**: mọi thao tác quản trị và thay đổi tài chính đều ghi ai làm, lúc nào, trước và sau.
- **Kiểm tra phía máy chủ**: mọi số tiền, giờ, quyền đều được máy chủ kiểm tra lại; giao diện chỉ hiển thị.
- **Tự cập nhật**: các màn chờ thay đổi từ người khác (booking, thanh toán, trận đấu, lời mời, màn chủ sân) tự tải lại khi quay lại tab và mỗi 30 giây.
- **Bảo mật tài khoản**:
  - Mã xác minh email hết hạn sau 15 phút; mã đặt lại mật khẩu hết hạn sau 10 phút; giới hạn số lần gửi lại.
  - Mật khẩu từ 8 tới 72 ký tự, có chữ và số.
  - Chủ sân dùng mật khẩu tạm phải đổi ở lần đăng nhập đầu.

---

## 6. Thuật ngữ

| Thuật ngữ | Nghĩa |
|---|---|
| Sân | Cơ sở cầu lông (venue), có địa chỉ, giờ mở cửa, nhiều sân con. |
| Sân con | Một mặt sân trong cơ sở (court), có mã, loại, mặt sân, bảng giá riêng. |
| Booking / đơn đặt sân | Một lần đặt một sân con theo khung giờ. Mã dạng `CT-YYYYMMDD-NNNN`. |
| Người đặt | Người chơi tạo booking và thanh toán cho chủ sân. |
| Người chơi cùng | Người được người đặt mời vào booking (tối đa 3). |
| Đối tác đã kết nối | Hai người chơi đã chấp nhận lời mời ghép cặp của nhau. |
| Hoa hồng / phí nền tảng | Khoản Courtly thu trên booking hoàn thành. |
| Kỳ đối soát | Khoảng thời gian quản trị viên chốt để gom hoa hồng phải trả. |
| Công nợ | Tổng hoa hồng chủ sân chưa thanh toán. |
| Elo | Điểm kỹ năng tính từ các trận đã xác nhận. |
| Baseline | Công thức chấm điểm phù hợp dự phòng khi model AI không sẵn sàng. |
