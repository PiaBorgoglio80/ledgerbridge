CREATE TABLE workspaces (
  id uuid PRIMARY KEY,
  created_at timestamptz NOT NULL DEFAULT now(),
  expires_at timestamptz NOT NULL,
  transaction_count integer NOT NULL DEFAULT 0 CHECK (transaction_count BETWEEN 0 AND 100)
);
CREATE TABLE bank_users (
  id uuid PRIMARY KEY,
  workspace_id uuid NOT NULL REFERENCES workspaces(id),
  email varchar(180) NOT NULL UNIQUE,
  password_hash varchar(100) NOT NULL,
  role varchar(12) NOT NULL CHECK (role IN ('CUSTOMER','REVIEWER')),
  UNIQUE (workspace_id, id)
);
CREATE TABLE kyc_cases (
  id uuid PRIMARY KEY,
  workspace_id uuid NOT NULL,
  customer_id uuid NOT NULL,
  status varchar(12) NOT NULL CHECK (status IN ('PENDING','APPROVED','REJECTED')),
  reference varchar(40) NOT NULL,
  version integer NOT NULL DEFAULT 1 CHECK (version > 0),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (workspace_id, customer_id),
  FOREIGN KEY (workspace_id, customer_id) REFERENCES bank_users(workspace_id, id)
);
CREATE TABLE accounts (
  id uuid PRIMARY KEY,
  workspace_id uuid NOT NULL REFERENCES workspaces(id),
  owner_id uuid,
  kind varchar(12) NOT NULL CHECK (kind IN ('CUSTOMER','CLEARING')),
  currency char(3) NOT NULL DEFAULT 'USD' CHECK (currency = 'USD'),
  balance_minor bigint NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (workspace_id,id),
  UNIQUE (workspace_id,owner_id),
  FOREIGN KEY (workspace_id,owner_id) REFERENCES bank_users(workspace_id,id),
  CHECK ((kind='CUSTOMER' AND owner_id IS NOT NULL AND balance_minor >= 0) OR (kind='CLEARING' AND owner_id IS NULL))
);
CREATE UNIQUE INDEX one_clearing_per_workspace ON accounts(workspace_id) WHERE kind='CLEARING';

-- A posting has exactly two equal, opposite legs by construction. There is no
-- independent writable entry table that could admit an unbalanced transaction.
CREATE TABLE postings (
  id uuid PRIMARY KEY,
  workspace_id uuid NOT NULL,
  actor_id uuid NOT NULL,
  debit_account_id uuid NOT NULL,
  credit_account_id uuid NOT NULL,
  amount_minor bigint NOT NULL CHECK (amount_minor BETWEEN 1 AND 1000000),
  kind varchar(12) NOT NULL CHECK (kind IN ('DEPOSIT','TRANSFER')),
  idempotency_key varchar(100) NOT NULL,
  request_hash char(64) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK (debit_account_id <> credit_account_id),
  UNIQUE (workspace_id, actor_id, idempotency_key),
  FOREIGN KEY (workspace_id,actor_id) REFERENCES bank_users(workspace_id,id),
  FOREIGN KEY (workspace_id,debit_account_id) REFERENCES accounts(workspace_id,id),
  FOREIGN KEY (workspace_id,credit_account_id) REFERENCES accounts(workspace_id,id)
);
CREATE INDEX posting_debits ON postings(workspace_id,debit_account_id,created_at DESC);
CREATE INDEX posting_credits ON postings(workspace_id,credit_account_id,created_at DESC);
CREATE VIEW ledger_entries AS
SELECT id AS posting_id, workspace_id, debit_account_id AS account_id, -amount_minor AS delta_minor, created_at FROM postings
UNION ALL
SELECT id, workspace_id, credit_account_id, amount_minor, created_at FROM postings;

CREATE TABLE audit_entries (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  workspace_id uuid NOT NULL REFERENCES workspaces(id),
  actor_id uuid NOT NULL,
  action varchar(40) NOT NULL,
  subject_id uuid NOT NULL,
  detail varchar(150) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY (workspace_id,actor_id) REFERENCES bank_users(workspace_id,id)
);
CREATE INDEX audit_by_workspace ON audit_entries(workspace_id,id DESC);
