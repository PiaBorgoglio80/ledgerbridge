package com.ledgerbridge.bank;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The authenticated workspace is transaction-local, never connection-global.
 * This makes a missing repository predicate fail closed under PostgreSQL RLS,
 * without leaking scope when Hikari returns a connection to its pool.
 */
@Component
final class WorkspaceScope {
    private final JdbcTemplate db;
    WorkspaceScope(JdbcTemplate db) { this.db = db; }

    void enter(UUID workspaceId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Workspace scope requires a transaction");
        }
        String current = db.queryForObject("SELECT current_setting('ledgerbridge.workspace_id', true)", String.class);
        String wanted = workspaceId.toString();
        if (current != null && !current.isEmpty() && !current.equals(wanted)) {
            throw new IllegalStateException("Cannot switch workspace within a transaction");
        }
        if (!wanted.equals(current)) {
            db.queryForObject("SELECT set_config('ledgerbridge.workspace_id', ?, true)", String.class, wanted);
        }
    }
}
