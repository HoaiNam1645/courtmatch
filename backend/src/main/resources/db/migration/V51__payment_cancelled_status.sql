-- S4: booking bi huy khi khoan thanh toan chua thu (cho thanh toan, giu cho tien mat) thi khoan do chuyen cancelled
-- thay vi de job tu danh dau expired; danh sach thanh toan cua chu san ghi dung "Da huy".
ALTER TABLE payments DROP CONSTRAINT payments_status_check;
ALTER TABLE payments ADD CONSTRAINT payments_status_check CHECK (status IN (
    'awaiting_payment', 'payer_reported', 'confirmed', 'rejected', 'expired', 'disputed', 'partially_refunded', 'refunded', 'cancelled'));
