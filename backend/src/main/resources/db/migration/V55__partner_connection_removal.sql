-- V55: Gop y #2/#3 - huy ket noi doi tac kem ly do; ket noi bi huy van giu dong (rang buoc plc_unique) de bat lai khi ghep cap lan nua.
ALTER TABLE player_connections
    ADD COLUMN removed_at     timestamptz,
    ADD COLUMN removed_by     uuid REFERENCES users (id) ON DELETE SET NULL,
    ADD COLUMN removal_reason varchar(300);

ALTER TABLE player_connections
    ADD CONSTRAINT plc_removal_check CHECK (status <> 'removed' OR (removed_at IS NOT NULL AND removal_reason IS NOT NULL));

COMMENT ON COLUMN player_connections.removal_reason IS 'Ly do nguoi huy nhap khi huy ket noi; nguoi con lai nhan duoc trong thong bao';
