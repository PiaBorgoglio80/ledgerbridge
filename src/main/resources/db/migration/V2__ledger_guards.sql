-- Preserve the meaning of debit and credit, even if a future service writes SQL.
ALTER TABLE postings ADD CONSTRAINT posting_key_format CHECK (idempotency_key ~ '^[A-Za-z0-9._:-]{8,100}$');
ALTER TABLE postings ADD CONSTRAINT posting_hash_format CHECK (request_hash ~ '^[a-f0-9]{64}$');
CREATE INDEX workspaces_expiry ON workspaces(expires_at);

CREATE FUNCTION check_posting_accounts() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    debit_kind text;
    credit_kind text;
    debit_owner uuid;
    credit_owner uuid;
    actor_role text;
BEGIN
    SELECT kind, owner_id INTO debit_kind, debit_owner FROM accounts
      WHERE workspace_id=NEW.workspace_id AND id=NEW.debit_account_id;
    SELECT kind, owner_id INTO credit_kind, credit_owner FROM accounts
      WHERE workspace_id=NEW.workspace_id AND id=NEW.credit_account_id;
    SELECT role INTO actor_role FROM bank_users WHERE workspace_id=NEW.workspace_id AND id=NEW.actor_id;
    IF actor_role IS DISTINCT FROM 'CUSTOMER' OR credit_kind IS DISTINCT FROM 'CUSTOMER' THEN
      RAISE EXCEPTION 'Invalid ledger actor or credit account' USING ERRCODE='23514';
    END IF;
    IF NEW.kind='DEPOSIT' AND (debit_kind IS DISTINCT FROM 'CLEARING' OR credit_owner IS DISTINCT FROM NEW.actor_id) THEN
      RAISE EXCEPTION 'Invalid deposit legs' USING ERRCODE='23514';
    END IF;
    IF NEW.kind='TRANSFER' AND (debit_kind IS DISTINCT FROM 'CUSTOMER' OR debit_owner IS DISTINCT FROM NEW.actor_id) THEN
      RAISE EXCEPTION 'Invalid transfer legs' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER posting_account_guard BEFORE INSERT ON postings FOR EACH ROW EXECUTE FUNCTION check_posting_accounts();

-- Active demo records cannot be edited or deleted through ordinary SQL.
-- The explicit purge job may delete them only after workspace expiry + grace.
CREATE FUNCTION protect_demo_history() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='UPDATE' THEN
      RAISE EXCEPTION 'Ledger/audit history is append-only' USING ERRCODE='23514';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM workspaces WHERE id=OLD.workspace_id AND expires_at<now()-interval '5 minutes') THEN
      RAISE EXCEPTION 'Active demo history cannot be removed' USING ERRCODE='23514';
    END IF;
    RETURN OLD;
END;
$$;
CREATE TRIGGER protect_postings BEFORE UPDATE OR DELETE ON postings FOR EACH ROW EXECUTE FUNCTION protect_demo_history();
CREATE TRIGGER protect_audit BEFORE UPDATE OR DELETE ON audit_entries FOR EACH ROW EXECUTE FUNCTION protect_demo_history();
