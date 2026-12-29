package com.ledgerbridge.bank;

import java.time.Instant;
import java.util.UUID;
import jakarta.validation.constraints.*;
import io.swagger.v3.oas.annotations.media.Schema;

public final class BankModels {
    private BankModels() {}
    public record KycSubmission(@NotBlank @Pattern(regexp="DEMO-[A-Z0-9]{4,24}") @Schema(example="DEMO-IDENTITY") String reference) {}
    public record KycDecision(@NotNull Decision decision,@Min(1) int expectedVersion) {}
    public enum Decision { APPROVED, REJECTED }
    public record Kyc(UUID id,UUID customerId,String status,String reference,int version,Instant updatedAt) {}
    public record Account(UUID id,UUID ownerId,String currency,long balanceMinor,Instant createdAt) {}
    public record Deposit(@Min(1) @Max(1000000) @Schema(description="USD cents (integer minor units)",example="25000") long amountMinor) {}
    public record Transfer(@NotNull UUID destinationAccountId,@Min(1) @Max(1000000) @Schema(description="USD cents (integer minor units)",example="7500") long amountMinor) {}
    public record Posting(UUID id,String kind,UUID debitAccountId,UUID creditAccountId,long amountMinor,Instant createdAt) {}
    public record PostingResult(Posting posting,boolean replayed) {}
    public record Entry(UUID postingId,UUID accountId,long deltaMinor,Instant createdAt) {}
    public record Audit(long id,UUID actorId,String action,UUID subjectId,String detail,Instant createdAt) {}
    public record Reconciliation(long postingCount,long netLedgerMinor,long mismatchedAccounts,boolean balanced) {}
}
