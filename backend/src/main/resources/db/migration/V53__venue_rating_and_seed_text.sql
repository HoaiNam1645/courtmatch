-- V53: S11 - du lieu nguoi dung nhin thay.
-- 1. Diem va so danh gia cua san luon tinh tu danh gia dang hien thi (seed cu ghi diem gia "4.6 - 74 danh gia").
-- 2. Tinh/thanh pho ghi co dau; mo ta va dia chi mau khong dau duoc viet lai.
-- 3. Binh luan danh gia mau va ly do lich su trang thai tu phien ban cu (nhac SePay) duoc viet lai co dau.

UPDATE venues v SET
    average_rating = COALESCE((SELECT round(avg(r.rating), 2) FROM venue_reviews r WHERE r.venue_id = v.id AND r.status = 'visible'), 0),
    review_count   = (SELECT count(*) FROM venue_reviews r WHERE r.venue_id = v.id AND r.status = 'visible');

UPDATE venues SET province = 'Đà Nẵng' WHERE province = 'Da Nang';

-- Mo ta mau dang "<ten> tai <quan>, Da Nang. Mo cua 05:00 - 23:00." (gio trong mo ta lech voi gio mo cua that).
UPDATE venues SET description = name || ' ở ' || district || ', Đà Nẵng.'
WHERE description LIKE '% tai %, Da Nang. Mo cua %';

UPDATE player_preferred_locations SET address = left(address, length(address) - length('Da Nang')) || 'Đà Nẵng'
WHERE address LIKE '%, Da Nang';

UPDATE venue_reviews SET comment = CASE comment
    WHEN 'San sach, den sang, chu san than thien.' THEN 'Sân sạch, đèn sáng, chủ sân thân thiện.'
    WHEN 'Gia tot nhung bai xe hoi chat vao gio cao diem.' THEN 'Giá tốt nhưng bãi xe hơi chật vào giờ cao điểm.'
    WHEN 'San VIP mat go rat dep, dat lich de.' THEN 'Sân VIP mặt gỗ rất đẹp, đặt lịch dễ.'
    WHEN 'San ok nhung hom do dieu hoa khong mat.' THEN 'Sân ổn nhưng hôm đó điều hoà không mát.'
    WHEN 'Nhan vien tra loi khong lich su.' THEN 'Nhân viên trả lời không lịch sự.'
    ELSE comment END
WHERE comment IN ('San sach, den sang, chu san than thien.', 'Gia tot nhung bai xe hoi chat vao gio cao diem.',
                  'San VIP mat go rat dep, dat lich de.', 'San ok nhung hom do dieu hoa khong mat.', 'Nhan vien tra loi khong lich su.');

UPDATE partner_reviews SET comment = CASE comment
    WHEN 'Ban danh chac tay, phoi hop tot o khu vuc luoi.' THEN 'Bạn đánh chắc tay, phối hợp tốt ở khu vực lưới.'
    WHEN 'Cu tan cong tot, can giu suc o set 3.' THEN 'Cú tấn công tốt, cần giữ sức ở set 3.'
    WHEN 'Trinh do cao, huong dan them nhieu cho toi.' THEN 'Trình độ cao, hướng dẫn thêm nhiều cho tôi.'
    WHEN 'Danh tot nhung it giao tiep trong tran.' THEN 'Đánh tốt nhưng ít giao tiếp trong trận.'
    ELSE comment END
WHERE comment IN ('Ban danh chac tay, phoi hop tot o khu vuc luoi.', 'Cu tan cong tot, can giu suc o set 3.',
                  'Trinh do cao, huong dan them nhieu cho toi.', 'Danh tot nhung it giao tiep trong tran.');

UPDATE booking_status_history SET reason = CASE reason
    WHEN 'Tao don, cho thanh toan' THEN 'Đã gửi yêu cầu đặt sân'
    WHEN 'Da nhan du tien qua SePay' THEN 'Chủ sân đã xác nhận nhận tiền'
    WHEN 'Da choi xong' THEN 'Đã chơi xong'
    WHEN 'Qua han thanh toan 10 phut' THEN 'Quá hạn thanh toán'
    WHEN 'Khung gio choi da ket thuc' THEN 'Khung giờ chơi đã kết thúc'
    WHEN 'Nguoi choi huy truoc gio choi' THEN 'Người chơi huỷ trước giờ chơi'
    ELSE reason END
WHERE reason IN ('Tao don, cho thanh toan', 'Da nhan du tien qua SePay', 'Da choi xong', 'Qua han thanh toan 10 phut',
                 'Khung gio choi da ket thuc', 'Nguoi choi huy truoc gio choi');

UPDATE bookings SET note = CASE note
    WHEN 'Nho chuan bi 2 ong cau.' THEN 'Nhờ chuẩn bị 2 ống cầu.'
    WHEN 'Ban dot xuat.' THEN 'Bận đột xuất.'
    WHEN 'Doi doi 4 nguoi.' THEN 'Đội đôi 4 người.'
    ELSE note END
WHERE note IN ('Nho chuan bi 2 ong cau.', 'Ban dot xuat.', 'Doi doi 4 nguoi.');
