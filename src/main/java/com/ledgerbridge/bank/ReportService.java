package com.ledgerbridge.bank;

import com.ledgerbridge.auth.Identity;
import com.ledgerbridge.bank.BankModels.Posting;
import com.ledgerbridge.bank.BankModels.Reconciliation;
import com.ledgerbridge.web.ApiException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** A bounded, workspace-scoped report. The demo has at most 100 postings. */
@Service
public class ReportService {
    private final BankService bank;
    public ReportService(BankService bank) { this.bank = bank; }

    public record Totals(long depositedMinor, long transferredMinor, long deposits, long transfers) {}
    public record Report(Instant generatedAt, String currency, Totals totals, Reconciliation reconciliation,
                         int matchedCount, List<Posting> postings) {
        public Report { postings = List.copyOf(postings); }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Report snapshot(Identity actor, String kind, String query) {
        actor.require("REVIEWER");
        String type = kind.toUpperCase(Locale.ROOT);
        String search = query.toLowerCase(Locale.ROOT).strip();
        if (!List.of("ALL", "DEPOSIT", "TRANSFER").contains(type) || !search.matches("[0-9a-f-]{0,36}"))
            throw ApiException.invalid("Select a valid posting type and a hexadecimal posting or account reference");
        // Both reads share one PostgreSQL snapshot, even while another session posts.
        List<Posting> all = bank.postings(actor);
        var reconciliation = bank.reconcile(actor);
        long deposited = 0, transferred = 0, deposits = 0, transfers = 0;
        for (Posting posting : all) {
            if (posting.kind().equals("DEPOSIT")) { deposited += posting.amountMinor(); deposits++; }
            else { transferred += posting.amountMinor(); transfers++; }
        }
        List<Posting> matches = all.stream()
            .filter(p -> type.equals("ALL") || type.equals(p.kind()))
            .filter(p -> search.isEmpty() || p.id().toString().contains(search)
                || p.debitAccountId().toString().contains(search) || p.creditAccountId().toString().contains(search))
            .toList();
        return new Report(Instant.now(), "USD", new Totals(deposited, transferred, deposits, transfers),
            reconciliation, matches.size(), matches);
    }

    /** Fields are exclusively server-generated UUIDs, enums, integers and ISO instants. */
    public static String csv(Report report) {
        StringBuilder result = new StringBuilder("posting_id,kind,debit_account_id,credit_account_id,amount_minor,currency,created_at\r\n");
        for (Posting p : report.postings()) {
            result.append(p.id()).append(',').append(p.kind()).append(',').append(p.debitAccountId()).append(',')
                .append(p.creditAccountId()).append(',').append(p.amountMinor()).append(',').append(report.currency())
                .append(',').append(p.createdAt()).append("\r\n");
        }
        return result.toString();
    }
}
