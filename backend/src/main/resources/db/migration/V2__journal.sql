-- Each movement has exactly one debit and one credit for the same INR amount.
-- A null debit wallet identifies the simulated cash asset account.
CREATE TABLE journal (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES accounts(id),
    request_key uuid NOT NULL,
    kind text NOT NULL CHECK (kind IN ('DEPOSIT','TRANSFER')),
    debit_wallet uuid REFERENCES wallets(id),
    credit_wallet uuid NOT NULL REFERENCES wallets(id),
    amount_paise bigint NOT NULL CHECK (amount_paise > 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (owner_id, request_key),
    CHECK ((kind = 'DEPOSIT') = (debit_wallet IS NULL)),
    CHECK (debit_wallet IS DISTINCT FROM credit_wallet)
);

CREATE VIEW ledger_entries AS
SELECT id AS transaction_id, 'DEBIT' AS side,
       coalesce(debit_wallet::text, 'SIMULATED_CASH') AS account_ref, amount_paise
FROM journal
UNION ALL
SELECT id, 'CREDIT', credit_wallet::text, amount_paise FROM journal;

CREATE FUNCTION protect_journal() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Post a compensating movement instead of editing the journal';
END;
$$;

CREATE TRIGGER journal_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON journal
FOR EACH STATEMENT EXECUTE FUNCTION protect_journal();

CREATE TABLE payment_outbox (
    transaction_id uuid PRIMARY KEY REFERENCES journal(id),
    created_at timestamptz NOT NULL DEFAULT now(),
    published_at timestamptz
);
