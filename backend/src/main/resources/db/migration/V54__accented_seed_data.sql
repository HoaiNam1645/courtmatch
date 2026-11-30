-- V54: S11 - du lieu mau nguoi dung nhin thay co dau, khop voi seeder moi va nghiep vu hien tai.
-- Chi sua dung cac gia tri mau cu (so khop nguyen van), khong dong toi du lieu nguoi dung that.

UPDATE roles SET name = 'Người chơi', description = 'Vai trò người chơi' WHERE code = 'player' AND name = 'Nguoi choi';
UPDATE roles SET name = 'Chủ sân', description = 'Vai trò chủ sân' WHERE code = 'owner' AND name = 'Chu san';
UPDATE roles SET name = 'Nhân viên sân', description = 'Vai trò nhân viên sân' WHERE code = 'staff' AND name = 'Nhan vien san';
UPDATE roles SET name = 'Quản trị viên', description = 'Vai trò quản trị viên' WHERE code = 'admin' AND name = 'Quan tri vien';

-- Thong bao mau: viet lai theo luong hien tai (thanh toan truc tiep cho chu san, huy theo chinh sach, khong con rut tien).
UPDATE notifications SET title = 'Chủ sân đã chấp nhận đặt sân',
    content = 'Đơn CT-20260924-0001 tại Sân Cầu Lông Hải Châu đã được chủ sân chấp nhận. Hãy thanh toán trực tiếp cho chủ sân theo hướng dẫn.'
WHERE title = 'Dat san thanh cong' AND content = 'Don CT-20260924-0001 tai San Cau Long Hai Chau da duoc xac nhan.';
UPDATE notifications SET title = 'Nhắc lịch chơi sắp tới', content = '18:00 ngày mai bạn có lịch tại Sân Cầu Lông Hải Châu, sân A.'
WHERE title = 'Nhac lich choi ngay mai' AND content = '18:00 ngay mai ban co lich tai San Cau Long Hai Chau, san A.';
UPDATE notifications SET title = 'Chờ thanh toán',
    content = 'Đơn CT-20260924-0002 sẽ hết hạn sau 10 phút nếu bạn chưa báo đã chuyển khoản hoặc chọn trả tiền mặt tại sân.'
WHERE title = 'Cho thanh toan' AND content = 'Don CT-20260924-0002 se het han sau 10 phut neu chua chuyen khoan.';
UPDATE notifications SET title = 'Bạn đã hủy đặt sân',
    content = 'Đơn CT-20260918-0004 đã được hủy. Chủ sân hoàn tiền theo chính sách hủy và sẽ báo cho bạn khi đã chuyển.'
WHERE title = 'Da huy dat san' AND content = 'Don CT-20260918-0004 da duoc huy, tien se hoan ve trong 1-3 ngay lam viec.';
UPDATE notifications SET title = 'Booking đã hết hạn thanh toán', content = 'Đơn CT-20260921-0005 đã hết hạn thanh toán. Bạn có thể chọn lịch khác.'
WHERE title = 'Don dat san da het han' AND content = 'Don CT-20260921-0005 het han thanh toan. Ban co the chon lich khac.';
UPDATE notifications SET title = 'Lời mời ghép cặp mới', content = 'Nguyen Van An muốn ghép cặp đánh đôi với bạn.'
WHERE title = 'Loi moi ghep cap moi' AND content = 'Nguyen Van An muon ghep cap danh doi voi ban.';
UPDATE notifications SET title = 'Lời mời ghép cặp được chấp nhận', content = 'Vu Ngoc Ha đã chấp nhận lời mời ghép cặp của bạn.'
WHERE title = 'Loi moi ghep cap duoc chap nhan' AND content = 'Vu Ngoc Ha da chap nhan loi moi ghep cap cua ban.';
UPDATE notifications SET title = 'Lời mời ghép cặp mới', content = 'Tran Thi Binh muốn ghép cặp đánh đôi nam nữ với bạn.'
WHERE title = 'Loi moi ghep cap moi' AND content = 'Tran Thi Binh muon ghep cap danh doi nam nu voi ban.';
UPDATE notifications SET title = 'Bạn được ghi vào một trận đấu',
    content = 'Trận đôi tại Sân Cầu Lông Cẩm Lệ đã được ghi kết quả. Hãy xác nhận hoặc báo sai trong 72 giờ.'
WHERE title = 'Tran dau da duoc tao' AND content = 'Tran doi tai San Cau Long Cam Le da duoc len lich.';
UPDATE notifications SET title = 'Nhắc xác nhận kết quả trận đấu',
    content = 'Kết quả trận đấu của bạn sẽ tự xác nhận sau 2 giờ nữa nếu không ai báo sai.'
WHERE title = 'Nhac tran dau' AND content = 'Tran dau cua ban bat dau sau 2 gio nua.';
UPDATE notifications SET type = 'booking_request', title = 'Yêu cầu đặt sân mới',
    content = 'Có yêu cầu đặt sân CT-20260925-0006 tại Sân Cầu Lông Hải Châu đang chờ bạn duyệt.',
    data_json = '{"bookingCode": "CT-20260925-0006", "route": "/owner/booking-requests"}'::jsonb
WHERE title = 'Co don dat san moi' AND content = 'Don CT-20260925-0006 tai San Cau Long Hai Chau da thanh toan thanh cong.';
UPDATE notifications SET title = 'Người chơi báo đã thanh toán',
    content = 'Người chơi báo đã chuyển khoản 126.000đ cho đơn CT-20260925-0006. Hãy kiểm tra tài khoản và xác nhận.',
    data_json = '{"bookingCode": "CT-20260925-0006", "route": "/owner/payments"}'::jsonb
WHERE title = 'Yeu cau rut tien dang cho duyet';

UPDATE partner_requests SET message = CASE message
    WHEN 'Chao ban, toi 19h thu 5 tuan nay minh danh doi nhe?' THEN 'Chào bạn, tối 19h thứ 5 tuần này mình đánh đôi nhé?'
    WHEN 'Ban co nhan tap cung nguoi moi khong?' THEN 'Bạn có nhận tập cùng người mới không?'
    WHEN 'Minh tim ban danh doi nam nu cuoi tuan, ban co ranh khong?' THEN 'Mình tìm bạn đánh đôi nam nữ cuối tuần, bạn có rảnh không?'
    ELSE message END
WHERE message IN ('Chao ban, toi 19h thu 5 tuan nay minh danh doi nhe?', 'Ban co nhan tap cung nguoi moi khong?',
                  'Minh tim ban danh doi nam nu cuoi tuan, ban co ranh khong?');

UPDATE reports SET description = CASE description
    WHEN 'Danh gia khong dung su that, nguoi viet chua tung den san.' THEN 'Đánh giá không đúng sự thật, người viết chưa từng đến sân.'
    WHEN 'Hen danh doi nhung khong den va khong bao truoc.' THEN 'Hẹn đánh đôi nhưng không đến và không báo trước.'
    ELSE description END
WHERE description IN ('Danh gia khong dung su that, nguoi viet chua tung den san.', 'Hen danh doi nhung khong den va khong bao truoc.');

UPDATE match_results SET note = CASE note
    WHEN 'Doi 1 thang 2-0' THEN 'Đội 1 thắng 2-0'
    WHEN 'Doi 1 thang 2-1' THEN 'Đội 1 thắng 2-1'
    WHEN 'Doi 2 thang 2-0' THEN 'Đội 2 thắng 2-0'
    ELSE note END
WHERE note IN ('Doi 1 thang 2-0', 'Doi 1 thang 2-1', 'Doi 2 thang 2-0');

UPDATE court_blocks SET reason = 'Bảo trì mặt sân định kỳ' WHERE reason = 'Bao tri mat san dinh ky';
UPDATE refunds SET reason = 'Hủy trước giờ chơi trên 24 tiếng, hoàn 100%' WHERE reason = 'Huy truoc gio choi tren 6 tieng, hoan 100%';

UPDATE partner_suggestions SET reason_json = jsonb_set(reason_json, '{summary}', to_jsonb(CASE reason_json ->> 'summary'
    WHEN 'Trinh do can bang, cung quan Hai Chau, cung phong cach tan cong' THEN 'Trình độ cân bằng, cùng quận Hải Châu, cùng phong cách tấn công'
    WHEN 'Trinh do cao hon mot bac, cung phong cach tan cong' THEN 'Trình độ cao hơn một bậc, cùng phong cách tấn công'
    WHEN 'Ty le thang tuong duong, lech khu vuc 8 km' THEN 'Tỷ lệ thắng tương đương, lệch khu vực 8 km'
    WHEN 'Cung cum ky nang va cung phong cach balanced' THEN 'Cùng cụm kỹ năng và cùng phong cách cân bằng'
    WHEN 'Cung cum ky nang, cung quan Hai Chau, cung phong cach tan cong' THEN 'Cùng cụm kỹ năng, cùng quận Hải Châu, cùng phong cách tấn công'
    WHEN 'Cung nhom trinh do nguoi moi, khu vuc gan nhau' THEN 'Cùng nhóm trình độ người mới, khu vực gần nhau'
    WHEN 'Trinh do can bang va cung phong cach balanced' THEN 'Trình độ cân bằng và cùng phong cách cân bằng'
    END))
WHERE reason_json ->> 'summary' IN ('Trinh do can bang, cung quan Hai Chau, cung phong cach tan cong', 'Trinh do cao hon mot bac, cung phong cach tan cong',
    'Ty le thang tuong duong, lech khu vuc 8 km', 'Cung cum ky nang va cung phong cach balanced',
    'Cung cum ky nang, cung quan Hai Chau, cung phong cach tan cong', 'Cung nhom trinh do nguoi moi, khu vuc gan nhau',
    'Trinh do can bang va cung phong cach balanced');

-- Ten quan trong dia chi, nhan dia diem va gioi thieu cua nguoi choi mau.
CREATE TEMP TABLE v54_districts (plain text PRIMARY KEY, accented text NOT NULL) ON COMMIT DROP;
INSERT INTO v54_districts VALUES ('Hai Chau', 'Hải Châu'), ('Thanh Khe', 'Thanh Khê'), ('Son Tra', 'Sơn Trà'),
    ('Ngu Hanh Son', 'Ngũ Hành Sơn'), ('Lien Chieu', 'Liên Chiểu'), ('Cam Le', 'Cẩm Lệ');

UPDATE player_preferred_locations l SET address = d.accented || ', Đà Nẵng'
FROM v54_districts d WHERE l.address = d.plain || ', Đà Nẵng';
UPDATE player_preferred_locations SET label = 'Gần nhà' WHERE label = 'Gan nha';
UPDATE player_profiles p SET bio = 'Người chơi khu vực ' || d.accented || ', thường chơi buổi tối.'
FROM v54_districts d WHERE p.bio = 'Nguoi choi khu vuc ' || d.plain || ', thuong choi buoi toi.';
