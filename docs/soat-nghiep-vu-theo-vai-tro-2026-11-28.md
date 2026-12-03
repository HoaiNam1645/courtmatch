# Soát nghiệp vụ theo vai trò — 28/11/2026

Cách làm: đóng vai từng bên (khách, người chơi A, người chơi B, người lạ C, chủ sân, admin), đi hết hành trình bằng tài khoản mới tạo qua luồng đăng ký thật, trên API và giao diện điện thoại (390px), với các job tự động đang bật như môi trường thật. Sau mỗi bước kiểm tra: ai bị ảnh hưởng, họ được báo gì, họ thấy gì.

Mức độ: **P0** chặn người dùng/hỏng nghiệp vụ cốt lõi · **P1** sai nghiệp vụ hoặc thiệt hại tiền/uy tín · **P2** thiếu thông tin/thông báo, dễ gây hiểu nhầm · **P3** nhỏ.

## P0
| # | Vai trò | Vấn đề | Bằng chứng |
|---|---|---|---|
| 1 | Khách | **Không ai đăng ký mới được.** Đăng ký xong, trang `/register/verify` trắng trơn (lỗi JS: thiếu import `maskRecoveryDestination`, từ 20/10). | `VerifyEmailPage.jsx:59`. E2E không đi luồng này vì tạo sẵn user trong DB; lint không bật `no-undef`. |
| 2 | Chủ sân | **Không nhận thông báo khi có yêu cầu đặt sân mới** (2.1.33 yêu cầu). Trang Tổng quan cũng không hiện số việc cần xử lý. Hạn duyệt chỉ 30 phút → yêu cầu dễ tự hết hạn, người chơi mất chỗ. | Đặt sân thật: chủ sân 0 thông báo; `BookingService.create` không gọi notifier. |

## P1
| # | Vai trò | Vấn đề |
|---|---|---|
| 3 | Khách | Trang chủ: bấm "Đặt lại" trong Bộ lọc sân làm sập trang (thiếu import `DEFAULT_VENUE_FILTERS`, `SearchDock.jsx:82`). |
| 4 | Người chơi, chủ sân | **Tiền mặt tại sân không dùng được**: sau khi chủ sân duyệt chỉ có 30 phút để bấm "đã thanh toán", quá hạn thì booking hết hạn. Người định trả tiền mặt khi tới sân phải báo khống hoặc mất chỗ. Tài liệu tự mâu thuẫn (2.1.35 hứa tiền mặt tại sân, 2.1.42 bắt hết hạn). **Cần chốt nghiệp vụ.** |
| 5 | Chủ sân | Hạn duyệt 30 phút cố định, không tính ban đêm (đặt 23:00 cho sáng mai → hết hạn khi chủ sân ngủ). Cần chốt. |
| 6 | Người chơi B | A đặt sân và gắn B làm đối tác: B **không được báo**, không thấy booking trong "Lịch đặt", mở chi tiết bị 404, không đồng ý/từ chối được, không nhận nhắc giờ chơi, không có gợi ý ghi trận. Chủ sân cũng không thấy tên B. |
| 7 | Người chơi, chủ sân | Người chơi **huỷ booking đã trả tiền**: booking huỷ nhưng thanh toán vẫn "đã xác nhận", không có khoản hoàn, không có chính sách huỷ (huỷ được tới sát giờ), người chơi không thấy gì về số tiền đã trả. Trái 2.1.31. Cần chốt chính sách hoàn. |
| 8 | Chủ sân | Booking dùng voucher: chủ sân thấy giá sân 130.000đ nhưng người chơi chỉ trả 104.000đ, **không có chỗ nào nói Courtly bù 26.000đ** → dễ từ chối xác nhận vì "trả thiếu". |
| 9 | Người chơi | Không có cách **báo cáo người chơi khác hay đánh giá đối tác sai sự thật**. Màn admin 2.3.36 và 2.3.37 chỉ có dữ liệu mẫu, chạy thật luôn trống. Trái 2.2.44. |
| 10 | Người chơi | **Cày Elo**: người đặt gắn được bất kỳ người chơi nào (không quen, không có mặt) vào trận ghi từ booking và tự nhập tỷ số; người kia không phản hồi 72 giờ thì tự xác nhận, Elo đổi. Elo dùng cho ghép cặp và điều kiện voucher. |
| 11 | Người chơi | Voucher chỉ thấy ở checkout: không có trang ưu đãi, không thông báo khi có voucher mới hay vừa đủ điều kiện, không thấy tiến độ (API đã có số hiện tại/yêu cầu). Mục "Ưu đãi" trang chủ là dữ liệu tĩnh; DB không có voucher nào. |
| 12 | Hệ thống | Job đối soát Elo hằng đêm chạy hơn 20 phút trong một giao dịch DB với ~6.000 trận (tính lại từng trận bằng truy vấn riêng). |

## P2
| # | Vai trò | Vấn đề |
|---|---|---|
| 13 | Người chơi (điện thoại) | Trang chi tiết sân rộng 680px trên màn 390px: cột giờ bên phải, ngày thứ 7, nút "Tiếp tục đặt", giờ mở cửa từng ngày bị cắt. Vẫn đặt được nhưng thiếu thông tin. |
| 14 | Người chơi | Trang chi tiết sân ghi "0 sân", "Chưa có giờ mở cửa" (API chi tiết thiếu `courtCount`/`todayOpenTime`). |
| 15 | Người chơi | Điểm sân seed giả ("4.6 · 74 đánh giá" trong khi thực tế 1); có 1 đánh giá thật thì tụt về "4.5 · 2". |
| 16 | Chủ sân (điện thoại) | "Báo cáo của khách", "Đánh giá của khách" tràn ngang, nút bị cắt. |
| 17 | Tất cả | ~40 chỗ hiện mã chức năng nội bộ ("2.1.28 · …", "2.2.5 · Vector kỹ năng") cho người dùng. |
| 18 | Tất cả | Thông điệp backend không dấu hiện thẳng cho người dùng: lỗi form, lý do từ chối trong thông báo ("San dang bao tri…"), dòng lịch sử booking ("Da gui yeu cau cho chu san"), "Tai khoan dang bi khoa". |
| 19 | Người mới | Hồ sơ ghi "Điểm kỹ năng 0" trong khi Elo thật 1000 (trang Hiệu suất ghi 1000). "Mức độ hoàn thiện" không nhắc khu vực + lịch rảnh, hai thứ bắt buộc để tìm đối tác. |
| 20 | Người chơi | Lời mời ghép cặp không có thời gian đề xuất (2.3.56 yêu cầu) → người nhận không biết mời chơi buổi nào. |
| 21 | Người chơi | Booking hoàn thành không có thông báo gợi ý ghi kết quả / đánh giá sân (đánh giá chỉ mở 7 ngày). |
| 22 | Người chơi | Trận bị "báo sai": người tạo không được báo, không biết để sửa tỷ số → 7 ngày sau trận tự huỷ, cũng không báo. |
| 23 | Người chơi | Không được báo khi nhận đánh giá đối tác (kể cả 2 sao, nhận xét xấu). |
| 24 | Chủ sân | Không được báo khi: có đánh giá sân mới; yêu cầu tự hết hạn vì mình không duyệt; người chơi không trả đúng hạn; admin duyệt/từ chối sân; admin chốt kỳ công nợ; hoa hồng sắp quá hạn. |
| 25 | Admin | Không được báo khi: chủ sân gửi sân mới/gửi duyệt lại; chủ sân báo đã trả công nợ. |
| 26 | Chủ sân | Đổi mật khẩu lần đầu bị lỗi 403 (trang gọi API báo cáo trước khi chuyển sang đổi mật khẩu). |
| 27 | Khách | Đăng nhập xong luôn về trang chủ, mất trang đang xem (vd đang chọn giờ ở trang sân). 16 trang cần đăng nhập đều ghi "Đăng nhập để xem hồ sơ", không có thanh điều hướng. |
| 28 | Hệ thống | Chỉ có MỘT chủ sân: hạn chế công nợ mức 1 chặn đặt sân toàn hệ thống, mức 2 ẩn toàn bộ sân. Cần chốt cách hiển thị cho người chơi. |

## P3
- Khoá người chơi: không có lý do/cách liên hệ; yêu cầu đặt sân đang chờ của họ vẫn hiện cho chủ sân không cảnh báo.
- Booking huỷ: khoản thanh toán chờ về sau hiện "Hết hạn" thay vì "Đã huỷ".
- Thông báo "người chơi huỷ" cho chủ sân mở trang danh sách chung, không mở đúng booking.
- Người tạo trận không được báo khi đối thủ xác nhận và Elo thay đổi.
- `/register/verify` (khi không có yêu cầu): hình nền đè lên thẻ nội dung.
- Tài liệu nhắc "nhân viên sân (staff)" nhưng hệ thống chỉ có player/owner/admin.

## Kiểm thử cần sửa
- E2E không có luồng đăng ký thật (nhập mã xác minh); cần thêm.
- Bật `no-undef` trong lint để bắt lỗi thiếu import.
- 6 file E2E công nợ giả định chủ sân mẫu không có công nợ sẵn; `admin-commission-detail` dùng loại báo cáo đã bỏ.
- Test Elo `reconcileExcludesLegacyManualMatches` treo trên dữ liệu ~6.000 trận.

## Đã làm đúng (đã kiểm)
Lời mời ghép cặp và phản hồi có thông báo đúng người; tìm đối tác lọc đúng (vị trí, lịch rảnh, Elo) và có lý do dễ hiểu; người chơi được báo khi chủ sân duyệt/từ chối/xác nhận thu tiền/hết hạn; chủ sân được báo khi người chơi báo đã trả và khi người chơi huỷ; nội dung chuyển khoản có trong thanh toán; job tự hoàn thành booking và ghi hoa hồng; trận ghi từ booking cập nhật Elo hai bên; đánh giá trùng bị chặn; huỷ booking trả lại voucher; điều kiện voucher tính đúng; khoá tài khoản chặn đăng nhập.

## Chưa kiểm trong đợt này
Luồng tranh chấp/hoàn tiền (đã có E2E và đã đối chiếu ma trận thông báo, chưa đi lại bằng tay), thanh toán công nợ hoa hồng đầu-cuối, chủ sân tạo sân mới qua giao diện, quên mật khẩu đầu-cuối, email thật (SMTP bị chặn ở local), giao diện máy tính cho từng hành trình, model AI.

## Dữ liệu thử đã tạo ở DB local
Tài khoản `audit.a@example.com`, `audit.a2@example.com` (mật khẩu `Courtly@123`), các booking `CT-20261128-0001` đến `0011`, 2 trận, 2 đánh giá đối tác, 1 đánh giá sân Sơn Trà, voucher `AUDITGIAM20`, `AUDITELO1100`.
