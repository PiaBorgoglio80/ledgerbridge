-- Fail closed on an omitted tenant predicate. Scope is set by the authenticated
-- service inside a JDBC transaction; an arbitrary SQL client can set the GUC,
-- so this is defence against query mistakes, not a compromised DB credential.
DO $$
DECLARE
    relation text;
BEGIN
    FOREACH relation IN ARRAY ARRAY['accounts','kyc_cases','postings','audit_entries']
    LOOP
        EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY', relation);
        EXECUTE format(
            'CREATE POLICY workspace_scope ON public.%I USING (workspace_id = nullif(current_setting(''ledgerbridge.workspace_id'', true), '''')::uuid) WITH CHECK (workspace_id = nullif(current_setting(''ledgerbridge.workspace_id'', true), '''')::uuid)',
            relation);
    END LOOP;
END
$$;
-- Views normally check permissions as the owner. PostgreSQL 16 supports
-- security_invoker, ensuring the derived ledger obeys the runtime's RLS.
ALTER VIEW public.ledger_entries SET (security_invoker = true);

-- The v2 trigger also runs inside the restricted maintenance search path.
-- Qualify its original table reference so purging cannot resolve another schema.
CREATE OR REPLACE FUNCTION public.protect_demo_history() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    IF TG_OP='UPDATE' THEN
      RAISE EXCEPTION 'Ledger/audit history is append-only' USING ERRCODE='23514';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM public.workspaces WHERE id=OLD.workspace_id AND expires_at<now()-interval '5 minutes') THEN
      RAISE EXCEPTION 'Active demo history cannot be removed' USING ERRCODE='23514';
    END IF;
    RETURN OLD;
END
$$;

-- No direct runtime DELETE, and no arbitrary expiry update. Privileged
-- operations are narrowly defined, with a fixed search_path and no dynamic SQL.
CREATE FUNCTION public.close_scoped_demo_workspace() RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    UPDATE public.workspaces SET expires_at=now()
      WHERE id=nullif(current_setting('ledgerbridge.workspace_id', true), '')::uuid AND expires_at>now();
    RETURN FOUND;
END
$$;

CREATE FUNCTION public.purge_expired_demo_workspaces() RETURNS integer
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    target uuid;
    removed integer := 0;
BEGIN
    FOR target IN SELECT id FROM public.workspaces
      WHERE expires_at<now()-interval '5 minutes'
      ORDER BY expires_at,id LIMIT 24 FOR UPDATE SKIP LOCKED
    LOOP
        DELETE FROM public.audit_entries WHERE workspace_id=target;
        DELETE FROM public.postings WHERE workspace_id=target;
        DELETE FROM public.accounts WHERE workspace_id=target;
        DELETE FROM public.kyc_cases WHERE workspace_id=target;
        DELETE FROM public.bank_users WHERE workspace_id=target;
        DELETE FROM public.workspaces WHERE id=target;
        removed := removed+1;
    END LOOP;
    RETURN removed;
END
$$;
REVOKE ALL ON FUNCTION public.close_scoped_demo_workspace() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.purge_expired_demo_workspaces() FROM PUBLIC;

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='ledgerbridge_app') THEN
        REVOKE DELETE ON TABLE public.workspaces, public.bank_users, public.kyc_cases,
            public.accounts, public.postings, public.audit_entries FROM ledgerbridge_app;
        REVOKE UPDATE (expires_at) ON TABLE public.workspaces FROM ledgerbridge_app;
        GRANT EXECUTE ON FUNCTION public.close_scoped_demo_workspace() TO ledgerbridge_app;
        GRANT EXECUTE ON FUNCTION public.purge_expired_demo_workspaces() TO ledgerbridge_app;
    END IF;
END
$$;

-- Cached balances cannot diverge from immutable journal legs at commit.
-- This is an independent database invariant; Java still validates inputs,
-- serializes workspace writes and reports business-domain errors.
CREATE FUNCTION public.assert_account_ledger_balance(target_workspace uuid, target_account uuid)
RETURNS void LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    cached bigint;
    journal numeric;
BEGIN
    SELECT balance_minor INTO cached FROM public.accounts
      WHERE workspace_id=target_workspace AND id=target_account;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Ledger account is missing or outside scope' USING ERRCODE='23514';
    END IF;
    SELECT coalesce(sum(delta_minor),0) INTO journal FROM public.ledger_entries
      WHERE workspace_id=target_workspace AND account_id=target_account;
    IF cached::numeric <> journal THEN
        RAISE EXCEPTION 'Account balance does not match ledger' USING ERRCODE='23514';
    END IF;
END
$$;

CREATE FUNCTION public.check_cached_balance() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    PERFORM public.assert_account_ledger_balance(NEW.workspace_id,NEW.id);
    RETURN NULL;
END
$$;

CREATE FUNCTION public.check_posting_commit() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    PERFORM public.assert_account_ledger_balance(NEW.workspace_id,NEW.debit_account_id);
    PERFORM public.assert_account_ledger_balance(NEW.workspace_id,NEW.credit_account_id);
    IF NOT EXISTS (SELECT FROM public.audit_entries
        WHERE workspace_id=NEW.workspace_id AND actor_id=NEW.actor_id
          AND subject_id=NEW.id AND action=NEW.kind || '_POSTED') THEN
        RAISE EXCEPTION 'Posting requires a matching audit entry' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END
$$;

-- Reject an upgrade over inconsistent data instead of silently accepting it.
DO $$
BEGIN
    IF EXISTS (SELECT FROM public.accounts a
      WHERE a.balance_minor::numeric<>(SELECT coalesce(sum(e.delta_minor),0) FROM public.ledger_entries e
          WHERE e.workspace_id=a.workspace_id AND e.account_id=a.id)) THEN
        RAISE EXCEPTION 'Existing account balance does not match ledger';
    END IF;
    IF EXISTS (SELECT FROM public.postings p WHERE NOT EXISTS
      (SELECT FROM public.audit_entries e WHERE e.workspace_id=p.workspace_id AND e.actor_id=p.actor_id
        AND e.subject_id=p.id AND e.action=p.kind || '_POSTED')) THEN
        RAISE EXCEPTION 'Existing posting is missing matching audit entry';
    END IF;
END
$$;
CREATE CONSTRAINT TRIGGER ledger_balance_at_commit AFTER INSERT OR UPDATE ON public.accounts
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION public.check_cached_balance();
CREATE CONSTRAINT TRIGGER posting_integrity_at_commit AFTER INSERT ON public.postings
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION public.check_posting_commit();
