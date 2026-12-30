package com.ledgerbridge.auth;

import com.ledgerbridge.web.ApiException;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

@Service
public class IdentityService {
    private final JdbcTemplate db;
    private final PasswordEncoder passwords;
    private final JwtEncoder encoder;
    private final String dummy;
    public IdentityService(JdbcTemplate db, PasswordEncoder passwords, JwtEncoder encoder) {
        this.db=db; this.passwords=passwords; this.encoder=encoder;
        this.dummy=passwords.encode(UUID.randomUUID().toString());
    }
    public Identity current(Jwt jwt) {
        UUID id;
        try { id=UUID.fromString(jwt.getSubject()); } catch (RuntimeException ex) { throw ApiException.unauthorized(); }
        return db.query("""
            SELECT u.id,u.workspace_id,u.role FROM bank_users u JOIN workspaces w ON w.id=u.workspace_id
            WHERE u.id=? AND w.expires_at>now()
            """,(r,n)->new Identity(r.getObject("id",UUID.class),r.getObject("workspace_id",UUID.class),r.getString("role")),id)
            .stream().findFirst().orElseThrow(ApiException::unauthorized);
    }
    public record Token(String accessToken,String tokenType,String role,UUID userId) {}
    public Token login(String email,String password) {
        if (password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) throw ApiException.unauthorized();
        record Credential(Identity identity,String hash) {}
        var credential=db.query("""
            SELECT u.id,u.workspace_id,u.role,u.password_hash FROM bank_users u JOIN workspaces w ON w.id=u.workspace_id
            WHERE u.email=? AND w.expires_at>now()
            """,(r,n)->new Credential(new Identity(r.getObject("id",UUID.class),r.getObject("workspace_id",UUID.class),r.getString("role")),r.getString("password_hash")),email.toLowerCase(java.util.Locale.ROOT))
            .stream().findFirst().orElse(null);
        if (!passwords.matches(password,credential==null?dummy:credential.hash()) || credential==null) throw ApiException.unauthorized();
        return token(credential.identity());
    }
    public Token token(Identity identity) {
        Instant now=Instant.now();
        var claims=JwtClaimsSet.builder().issuer("ledgerbridge").subject(identity.id().toString())
            .audience(java.util.List.of("ledgerbridge-api")).id(UUID.randomUUID().toString())
            .issuedAt(now).expiresAt(now.plusSeconds(900)).build();
        String value=encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims)).getTokenValue();
        return new Token(value,"Bearer",identity.role(),identity.id());
    }
}
