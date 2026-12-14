-- Only explicitly chosen public names appear in a recipient lookup.
ALTER TABLE accounts ADD COLUMN display_name varchar(60);
ALTER TABLE accounts ADD COLUMN payment_handle varchar(30);
CREATE UNIQUE INDEX accounts_payment_handle_uq ON accounts (payment_handle)
    WHERE payment_handle IS NOT NULL;

-- A request exists before money moves. Only a completed one can point at a journal row.
CREATE TABLE payment_attempts (
    id uuid PRIMARY KEY,
    reference_no bigint GENERATED ALWAYS AS IDENTITY (START WITH 10001) UNIQUE,
    owner_id uuid NOT NULL REFERENCES accounts(id),
    request_key uuid NOT NULL,
    kind text NOT NULL CHECK (kind IN ('TRANSFER','DEPOSIT')),
    debit_wallet uuid REFERENCES wallets(id),
    credit_wallet uuid NOT NULL REFERENCES wallets(id),
    debit_name varchar(60) NOT NULL,
    credit_name varchar(60) NOT NULL,
    amount_paise bigint NOT NULL CHECK (amount_paise > 0),
    status text NOT NULL DEFAULT 'PENDING',
    failure_code text,
    journal_id uuid REFERENCES journal(id),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    resolved_at timestamptz,
    UNIQUE (owner_id, request_key),
    CHECK ((kind = 'DEPOSIT') = (debit_wallet IS NULL)),
    CHECK (debit_wallet IS DISTINCT FROM credit_wallet),
    CHECK (
        (status='PENDING' AND journal_id IS NULL AND failure_code IS NULL AND resolved_at IS NULL)
        OR (status='COMPLETED' AND journal_id IS NOT NULL AND journal_id=id
            AND failure_code IS NULL AND resolved_at IS NOT NULL)
        OR (status='FAILED' AND journal_id IS NULL AND failure_code IS NOT NULL AND resolved_at IS NOT NULL)
    )
);

-- No UPDATE on immutable financial records. Old keys and IDs keep working.
INSERT INTO payment_attempts
    (id,owner_id,request_key,kind,debit_wallet,credit_wallet,debit_name,credit_name,
     amount_paise,status,journal_id,created_at,resolved_at)
SELECT id,owner_id,request_key,kind,debit_wallet,credit_wallet,
       CASE WHEN kind='DEPOSIT' THEN 'Simulated cash' ELSE 'Wallet •• ' || right(debit_wallet::text,4) END,
       'Wallet •• ' || right(credit_wallet::text,4), amount_paise,'COMPLETED',id,created_at,created_at
FROM journal ORDER BY created_at, id;

CREATE INDEX attempts_owner_recent ON payment_attempts(owner_id, created_at DESC, reference_no DESC);
CREATE INDEX attempts_incoming_recent ON payment_attempts(credit_wallet, created_at DESC, reference_no DESC)
    WHERE kind='TRANSFER' AND status='COMPLETED';
CREATE INDEX attempts_pending ON payment_attempts(created_at) WHERE status='PENDING';
