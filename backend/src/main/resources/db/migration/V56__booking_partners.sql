-- V56: mot booking moi duoc toi da 3 nguoi choi cung (danh doi du 4 nguoi); moi nguoi tra loi rieng.
-- Chuyen du lieu tu cot partner_* cua bookings (S5, chi 1 nguoi) sang bang moi roi bo cac cot cu.
CREATE TABLE booking_partners (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    booking_id     uuid        NOT NULL REFERENCES bookings (id) ON DELETE CASCADE,
    user_id        uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    position       smallint    NOT NULL,
    status         varchar(20) NOT NULL DEFAULT 'invited',
    responded_at   timestamptz,
    decline_reason varchar(300),
    created_at     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT bp_unique_user UNIQUE (booking_id, user_id),
    CONSTRAINT bp_unique_position UNIQUE (booking_id, position),
    CONSTRAINT bp_position_check CHECK (position BETWEEN 1 AND 3),
    CONSTRAINT bp_status_check CHECK (status IN ('invited', 'accepted', 'declined'))
);
CREATE INDEX bp_user_idx ON booking_partners (user_id);

COMMENT ON TABLE booking_partners IS 'Nguoi choi cung trong booking (toi da 3): moi nguoi duoc bao va tra loi tham gia/khong tham gia rieng';

INSERT INTO booking_partners (booking_id, user_id, position, status, responded_at, decline_reason, created_at)
SELECT id, partner_user_id, 1, coalesce(partner_status, 'accepted'), partner_responded_at, partner_decline_reason, created_at
FROM bookings WHERE partner_user_id IS NOT NULL;

DROP INDEX IF EXISTS bookings_partner_user_idx;
ALTER TABLE bookings
    DROP CONSTRAINT IF EXISTS bookings_partner_status_check,
    DROP CONSTRAINT IF EXISTS bookings_partner_status_presence,
    DROP COLUMN partner_user_id,
    DROP COLUMN partner_status,
    DROP COLUMN partner_responded_at,
    DROP COLUMN partner_decline_reason;
