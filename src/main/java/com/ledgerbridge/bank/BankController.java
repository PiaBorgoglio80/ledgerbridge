package com.ledgerbridge.bank;

import com.ledgerbridge.auth.IdentityService;
import com.ledgerbridge.bank.BankModels.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@SecurityRequirement(name="bearerAuth")
public class BankController {
    private final BankService bank;
    private final IdentityService identity;
    public BankController(BankService bank,IdentityService identity) { this.bank=bank;this.identity=identity; }
    @GetMapping("/kyc/me") Kyc myKyc(@AuthenticationPrincipal Jwt jwt) { return bank.myKyc(identity.current(jwt)); }
    @PostMapping("/kyc/submissions") Kyc submit(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody KycSubmission body) { return bank.submit(identity.current(jwt),body); }
    @GetMapping("/kyc/reviews") List<Kyc> pending(@AuthenticationPrincipal Jwt jwt) { return bank.pending(identity.current(jwt)); }
    @PostMapping("/kyc/reviews/{id}/decision") Kyc decide(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@Valid @RequestBody KycDecision body) { return bank.decide(identity.current(jwt),id,body); }
    @PostMapping("/accounts") Account open(@AuthenticationPrincipal Jwt jwt) { return bank.open(identity.current(jwt)); }
    @GetMapping("/accounts") List<Account> accounts(@AuthenticationPrincipal Jwt jwt) { return bank.accounts(identity.current(jwt)); }
    @GetMapping("/accounts/{id}/ledger") List<Entry> entries(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id) { return bank.entries(identity.current(jwt),id); }
    @PostMapping("/accounts/{id}/deposits") PostingResult deposit(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Deposit body) { return bank.deposit(identity.current(jwt),id,body.amountMinor(),key); }
    @PostMapping("/accounts/{id}/transfers") PostingResult transfer(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Transfer body) { return bank.transfer(identity.current(jwt),id,body.destinationAccountId(),body.amountMinor(),key); }
    @GetMapping("/audit") List<Audit> audit(@AuthenticationPrincipal Jwt jwt) { return bank.auditTrail(identity.current(jwt)); }
    @GetMapping("/reconciliation") Reconciliation reconciliation(@AuthenticationPrincipal Jwt jwt) { return bank.reconcile(identity.current(jwt)); }
}
