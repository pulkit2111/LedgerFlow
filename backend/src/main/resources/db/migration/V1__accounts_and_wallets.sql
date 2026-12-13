CREATE TABLE accounts (
    id uuid PRIMARY KEY,
    email varchar(254) NOT NULL UNIQUE CHECK (email = lower(email)),
    password_hash varchar(255) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE wallets (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL UNIQUE REFERENCES accounts(id),
    currency varchar(3) NOT NULL DEFAULT 'INR' CHECK (currency = 'INR'),
    balance_paise bigint NOT NULL DEFAULT 0 CHECK (balance_paise >= 0),
    created_at timestamptz NOT NULL DEFAULT now()
);
