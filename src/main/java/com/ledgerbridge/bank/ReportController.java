package com.ledgerbridge.bank;

import com.ledgerbridge.auth.IdentityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reports")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Reporting", description = "Reviewer-only snapshot and filtered export of the current fictional workspace.")
public class ReportController {
    private final ReportService reports;
    private final IdentityService identity;

    public ReportController(ReportService reports, IdentityService identity) {
        this.reports = reports;
        this.identity = identity;
    }

    @GetMapping("/transactions")
    @Operation(summary = "Read a consistent transaction report", description = "Totals cover the whole workspace; postings can be filtered by kind (ALL, DEPOSIT, TRANSFER) and a hexadecimal ID fragment. Reviewer only.")
    ResponseEntity<ReportService.Report> transactions(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "ALL") String kind, @RequestParam(defaultValue = "") String query) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reports.snapshot(identity.current(jwt), kind, query));
    }

    @GetMapping(value = "/transactions.csv", produces = "text/csv")
    @Operation(summary = "Export matching transaction postings as CSV", description = "Fictional data only. Amounts are integer USD cents. The same filters and workspace authorization apply.")
    ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "ALL") String kind, @RequestParam(defaultValue = "") String query) {
        var report = reports.snapshot(identity.current(jwt), kind, query);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ledgerbridge-transactions.csv\"")
            .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
            .body(ReportService.csv(report).getBytes(StandardCharsets.UTF_8));
    }
}
