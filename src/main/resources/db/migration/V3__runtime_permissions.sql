-- The disposable deployment provisions this login before migration.
-- Tests may deliberately use an owner to install fault-injection fixtures.
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='ledgerbridge_app') THEN
        REVOKE CREATE ON SCHEMA public FROM PUBLIC;
        GRANT USAGE ON SCHEMA public TO ledgerbridge_app;
        GRANT SELECT, INSERT, DELETE ON TABLE public.workspaces, public.bank_users,
            public.kyc_cases, public.accounts, public.postings, public.audit_entries TO ledgerbridge_app;
        GRANT UPDATE (expires_at, transaction_count) ON TABLE public.workspaces TO ledgerbridge_app;
        GRANT UPDATE (status, reference, version, updated_at) ON TABLE public.kyc_cases TO ledgerbridge_app;
        GRANT UPDATE (balance_minor) ON TABLE public.accounts TO ledgerbridge_app;
        GRANT SELECT ON TABLE public.ledger_entries TO ledgerbridge_app;
        GRANT USAGE ON SEQUENCE public.audit_entries_id_seq TO ledgerbridge_app;
        -- No schema DDL, TRUNCATE, flyway history or UPDATE on posting/audit history.
    END IF;
END
$$;
