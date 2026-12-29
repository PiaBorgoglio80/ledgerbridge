package com.ledgerbridge.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final IdentityService identities;
    public AuthController(IdentityService identities) { this.identities=identities; }
    public record Login(@NotBlank @Email @Size(max=180) String email,@NotBlank @Size(max=70) String password) {}
    @PostMapping("/login")
    IdentityService.Token login(@Valid @RequestBody Login body) { return identities.login(body.email(),body.password()); }
}
