-- S5: doi tac B duoc gan vao booking phai biet va tra loi: duoc moi (invited), tham gia (accepted) hoac khong tham gia (declined).
-- Booking cu co doi tac coi nhu da tham gia de khong doi y nghia du lieu da co.
ALTER TABLE bookings
    ADD COLUMN partner_status         varchar(20),
    ADD COLUMN partner_responded_at   timestamptz,
    ADD COLUMN partner_decline_reason varchar(300);

UPDATE bookings SET partner_status = 'accepted' WHERE partner_user_id IS NOT NULL;

ALTER TABLE bookings
    ADD CONSTRAINT bookings_partner_status_check
        CHECK (partner_status IS NULL OR partner_status IN ('invited', 'accepted', 'declined')),
    -- Mot chieu: co doi tac thi phai co trang thai. Nguoc lai khong rang buoc vi xoa tai khoan B (ON DELETE SET NULL)
    -- se lam partner_user_id thanh NULL trong khi trang thai van con.
    ADD CONSTRAINT bookings_partner_status_presence
        CHECK (partner_user_id IS NULL OR partner_status IS NOT NULL);

CREATE INDEX IF NOT EXISTS bookings_partner_user_idx ON bookings (partner_user_id) WHERE partner_user_id IS NOT NULL;
