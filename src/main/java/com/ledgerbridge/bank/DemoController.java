package com.ledgerbridge.bank;

import org.springframework.http.CacheControl;
import com.ledgerbridge.auth.IdentityService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/demo")
@Tag(name="Demo workspace", description="Disposable fictional identities; never use real identity data.")
public class DemoController {
    private final DemoService demo;
    private final IdentityService identities;
    public DemoController(DemoService demo,IdentityService identities) { this.demo=demo;this.identities=identities; }
    @DeleteMapping("/sessions/current")
    @Operation(summary="Close my temporary workspace",description="Immediately expires credentials for all roles; history remains until cleanup grace.")
    @SecurityRequirement(name="bearerAuth")
    ResponseEntity<Void> close(@AuthenticationPrincipal Jwt jwt) {
        demo.close(identities.current(jwt));
        return ResponseEntity.noContent().build();
    }
    @PostMapping("/sessions")
    @Operation(summary="Provision fictional workspace",description="Only when demo mode is enabled. Returns temporary credentials. Do not log or persist tokens.")
    ResponseEntity<DemoService.Session> start() { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(demo.start()); }
}
