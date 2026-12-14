CREATE INDEX transfer_usage ON payment_attempts(owner_id,resolved_at)
    INCLUDE (amount_paise) WHERE kind='TRANSFER' AND status='COMPLETED';

CREATE TABLE transfer_risk (
    transaction_id uuid PRIMARY KEY REFERENCES payment_attempts(id),
    checked_at timestamptz NOT NULL,
    score integer NOT NULL CHECK (score BETWEEN 0 AND 100),
    large_amount boolean NOT NULL,
    rapid boolean NOT NULL,
    daily_limit boolean NOT NULL,
    frequency_limit boolean NOT NULL
);
