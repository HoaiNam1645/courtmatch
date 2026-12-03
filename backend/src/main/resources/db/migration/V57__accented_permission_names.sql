-- Tên quyền chi tiết hiển thị ở màn phân quyền: thêm dấu tiếng Việt.
UPDATE permissions p SET name = v.name
FROM (VALUES
    ('booking.cancel', 'Hủy đặt sân'),
    ('booking.create', 'Tạo yêu cầu đặt sân'),
    ('booking.review', 'Xác nhận hoặc từ chối yêu cầu đặt sân'),
    ('booking.view_own', 'Xem lịch sử đặt sân của mình'),
    ('court.block', 'Khóa và mở khóa khung giờ sân'),
    ('court.manage', 'Quản lý sân con và bảng giá'),
    ('finance.commission.manage', 'Xử lý công nợ hoa hồng'),
    ('finance.commission.view', 'Xem công nợ hoa hồng'),
    ('finance.fee.config', 'Thiết lập phí nền tảng'),
    ('finance.payout.confirm', 'Xác nhận giao dịch chi trả'),
    ('finance.withdrawal.request', 'Gửi yêu cầu rút tiền'),
    ('finance.withdrawal.review', 'Duyệt yêu cầu rút tiền'),
    ('match.record', 'Ghi nhận kết quả trận đấu'),
    ('matching.manage', 'Nhập, kích hoạt và quay lại phiên bản model AI'),
    ('matching.view', 'Xem phân tích và lịch sử ghép cặp'),
    ('owner.verify', 'Xác minh tài khoản chủ sân'),
    ('partner.match', 'Sử dụng tính năng ghép cặp đối tác'),
    ('payment.view', 'Xem lịch sử thanh toán'),
    ('refund.process', 'Xử lý hoàn tiền'),
    ('report.handle', 'Xử lý báo cáo vi phạm'),
    ('stats.system.view', 'Xem thống kê hệ thống'),
    ('user.manage', 'Quản lý tài khoản người dùng'),
    ('user.role.assign', 'Phân quyền vai trò người dùng'),
    ('venue.approve', 'Phê duyệt sân cầu lông'),
    ('venue.create', 'Thêm sân cầu lông mới'),
    ('venue.reject', 'Từ chối sân cầu lông'),
    ('venue.update', 'Cập nhật thông tin sân'),
    ('voucher.manage', 'Quản lý voucher giảm giá')
) AS v(code, name)
WHERE p.code = v.code;
