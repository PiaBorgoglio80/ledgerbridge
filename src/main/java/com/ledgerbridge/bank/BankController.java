package com.ledgerbridge.bank;

import com.ledgerbridge.auth.IdentityService;
import com.ledgerbridge.bank.BankModels.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Banking", description = "Workspace-isolated operations with fictional USD amounts in cents.")
public class BankController {
    private final BankService bank;
    private final IdentityService identity;

    public BankController(BankService bank, IdentityService identity) {
        this.bank = bank;
        this.identity = identity;
    }

    @GetMapping("/kyc/me")
    @Operation(summary = "Read my KYC case", description = "Customer only. Returns 404 until a case is submitted.")
    Kyc myKyc(@AuthenticationPrincipal Jwt jwt) {
        return bank.myKyc(identity.current(jwt));
    }

    @PostMapping("/kyc/submissions")
    @Operation(summary = "Submit fictional KYC", description = "Customer only. Use a DEMO- reference, never real personal data.")
    Kyc submit(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody KycSubmission body) {
        return bank.submit(identity.current(jwt), body);
    }

    @GetMapping("/kyc/reviews")
    @Operation(summary = "List pending KYC cases", description = "Reviewer only; scoped to the reviewer's workspace.")
    List<Kyc> pending(@AuthenticationPrincipal Jwt jwt) {
        return bank.pending(identity.current(jwt));
    }

    @PostMapping("/kyc/reviews/{id}/decision")
    @Operation(summary = "Decide KYC", description = "Reviewer only. A stale case version or invalid state returns 409.")
    Kyc decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody KycDecision body) {
        return bank.decide(identity.current(jwt), id, body);
    }

    @PostMapping("/accounts")
    @Operation(summary = "Open the approved customer's account", description = "Customer only. Requires approved KYC; repeating returns the existing account.")
    Account open(@AuthenticationPrincipal Jwt jwt) {
        return bank.open(identity.current(jwt));
    }

    @GetMapping("/accounts")
    @Operation(summary = "List my accounts", description = "Customer only; returns accounts belonging to the authenticated user.")
    List<Account> accounts(@AuthenticationPrincipal Jwt jwt) {
        return bank.accounts(identity.current(jwt));
    }

    @GetMapping("/accounts/{id}/ledger")
    @Operation(summary = "Read my account entries", description = "Customer only. At most 100 signed legs, most recent first.")
    List<Entry> entries(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return bank.entries(identity.current(jwt), id);
    }

    @PostMapping("/accounts/{id}/deposits")
    @Operation(summary = "Simulate a deposit", description = "Customer only. Posts equal opposite legs from fictional clearing into the owned account; never moves real money.")
    PostingResult deposit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                          @Parameter(description = "Unique client operation key (8–100 characters). Reuse for an identical retry.", example = "deposit-demo-001")
                          @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Deposit body) {
        return bank.deposit(identity.current(jwt), id, body.amountMinor(), key);
    }

    @PostMapping("/accounts/{id}/transfers")
    @Operation(summary = "Transfer fictional funds", description = "Customer only. Atomic debit/credit in the same workspace. Insufficient funds or a conflicting idempotency key returns 409.")
    PostingResult transfer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                           @Parameter(description = "Unique client operation key (8–100 characters). Reuse for an identical retry.", example = "transfer-demo-001")
                           @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Transfer body) {
        return bank.transfer(identity.current(jwt), id, body.destinationAccountId(), body.amountMinor(), key);
    }

    @GetMapping("/audit")
    @Operation(summary = "Read the workspace audit trail", description = "Reviewer only. Last 150 append-only demo records.")
    List<Audit> audit(@AuthenticationPrincipal Jwt jwt) {
        return bank.auditTrail(identity.current(jwt));
    }

    @GetMapping("/ledger/postings")
    @Operation(summary = "Read the workspace's balanced postings", description = "Reviewer only. At most 100 two-legged postings.")
    List<Posting> postings(@AuthenticationPrincipal Jwt jwt) {
        return bank.postings(identity.current(jwt));
    }

    @GetMapping("/reconciliation")
    @Operation(summary = "Reconcile account balances against ledger entries", description = "Reviewer only. A valid ledger has zero net movement and zero mismatched account balances.")
    Reconciliation reconciliation(@AuthenticationPrincipal Jwt jwt) {
        return bank.reconcile(identity.current(jwt));
    }
}
