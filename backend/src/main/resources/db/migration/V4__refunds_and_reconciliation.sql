ALTER TABLE journal DROP CONSTRAINT journal_kind_check,
    ADD COLUMN refund_of uuid REFERENCES journal(id),
    ADD CONSTRAINT journal_kind_check CHECK (kind IN ('DEPOSIT','TRANSFER','REFUND')),
    ADD CONSTRAINT journal_refund_link CHECK ((kind='REFUND')=(refund_of IS NOT NULL)),
    ADD CONSTRAINT one_refund_per_transfer UNIQUE (refund_of);

-- A valid reversal exactly mirrors a transfer. Never edit the original posting.
CREATE FUNCTION check_refund_pair() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM journal j JOIN wallets w ON w.id=j.credit_wallet
        WHERE j.id=NEW.refund_of AND j.kind='TRANSFER' AND w.owner_id=NEW.owner_id
          AND j.credit_wallet=NEW.debit_wallet AND j.debit_wallet=NEW.credit_wallet
          AND j.amount_paise=NEW.amount_paise
    ) THEN
        RAISE EXCEPTION 'Refund must mirror a completed transfer';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER validate_refund BEFORE INSERT ON journal
FOR EACH ROW WHEN (NEW.kind='REFUND') EXECUTE FUNCTION check_refund_pair();

ALTER TABLE payment_attempts DROP CONSTRAINT payment_attempts_kind_check,
    ADD COLUMN refund_of uuid REFERENCES journal(id),
    ADD CONSTRAINT payment_attempts_kind_check CHECK (kind IN ('DEPOSIT','TRANSFER','REFUND')),
    ADD CONSTRAINT attempts_refund_link CHECK ((kind='REFUND')=(refund_of IS NOT NULL));

DROP INDEX attempts_incoming_recent;
CREATE INDEX attempts_incoming_recent ON payment_attempts(credit_wallet,created_at DESC,reference_no DESC)
    WHERE kind IN ('TRANSFER','REFUND') AND status='COMPLETED';

CREATE INDEX journal_by_debit ON journal(debit_wallet);
CREATE INDEX journal_by_credit ON journal(credit_wallet);

-- Compare both totals in one consistent snapshot, including wallets with no postings.
CREATE VIEW wallet_reconciliation AS
SELECT w.id AS wallet_id, w.owner_id, w.balance_paise AS stored_paise,
       totals.expected AS ledger_paise, w.balance_paise-totals.expected AS difference_paise
FROM wallets w
CROSS JOIN LATERAL (
    SELECT coalesce(sum(m.delta),0) AS expected FROM (
        SELECT amount_paise AS delta FROM journal WHERE credit_wallet=w.id
        UNION ALL
        SELECT -amount_paise FROM journal WHERE debit_wallet=w.id
    ) m
) totals;
