package com.ledgerbridge.auth;

import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@Tag(name="Authentication",description="Short-lived audience-bound JWT for temporary demo roles.")
public class AuthController {
    private final IdentityService identities;
    public AuthController(IdentityService identities) { this.identities=identities; }
    public record Login(@NotBlank @Email @Size(max=180) String email,@NotBlank @Size(max=70) String password) {}
    @PostMapping("/login")
    @Operation(summary="Authenticate a temporary role",description="Use fictional credentials from your own session. Login is rate limited.")
    IdentityService.Token login(@Valid @RequestBody Login body) { return identities.login(body.email(),body.password()); }
}
