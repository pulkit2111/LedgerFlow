ALTER TABLE payment_outbox ADD COLUMN consumed_at timestamptz;
CREATE INDEX outbox_waiting ON payment_outbox (created_at) WHERE consumed_at IS NULL;

CREATE TABLE payment_notifications (
    owner_id uuid NOT NULL REFERENCES accounts(id),
    transaction_id uuid NOT NULL REFERENCES journal(id),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    read_at timestamptz,
    PRIMARY KEY(owner_id,transaction_id)
);
CREATE INDEX inbox_recent ON payment_notifications(owner_id,created_at DESC);
