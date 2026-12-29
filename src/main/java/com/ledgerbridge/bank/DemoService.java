package com.ledgerbridge.bank;

import com.ledgerbridge.auth.Identity;
import com.ledgerbridge.auth.IdentityService;
import com.ledgerbridge.web.ApiException;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DemoService {
    private final JdbcTemplate db;
    private final IdentityService identity;
    private final PasswordEncoder passwords;
    private final BankService bank;
    private final boolean enabled;
    private final int maxWorkspaces,minutes;
    public DemoService(JdbcTemplate db,IdentityService identity,PasswordEncoder passwords,BankService bank,
        @Value("${ledgerbridge.demo-enabled}") boolean enabled,
        @Value("${ledgerbridge.demo-max-workspaces}") int maxWorkspaces,
        @Value("${ledgerbridge.demo-session-minutes}") int minutes) {
        this.db=db;this.identity=identity;this.passwords=passwords;this.bank=bank;this.enabled=enabled;this.maxWorkspaces=maxWorkspaces;this.minutes=minutes;
    }
    public record DemoActor(String email,String password,IdentityService.Token token) {}
    public record Session(UUID workspaceId,Instant expiresAt,DemoActor customer,DemoActor reviewer,DemoActor recipient,UUID recipientAccountId) {}
    @Transactional
    public Session start() {
        if(!enabled) throw ApiException.missing();
        // Serialize admission, including parallel requests. Restrict creation
        // to 12 workspaces per minute and an upper bound on active sessions.
        db.query("SELECT pg_advisory_xact_lock(74291123)",r->{});
        long active=db.queryForObject("SELECT COUNT(*) FROM workspaces WHERE expires_at>now()",Long.class);
        long recent=db.queryForObject("SELECT COUNT(*) FROM workspaces WHERE created_at>now()-interval '1 minute'",Long.class);
        if(active>=maxWorkspaces || recent>=12) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,"DEMO_CAPACITY","Demo capacity reached. Try again later.");
        UUID w=UUID.randomUUID();
        Instant expires=Instant.now().plusSeconds(minutes*60L);
        db.update("INSERT INTO workspaces(id,expires_at) VALUES (?,?)",w,java.sql.Timestamp.from(expires));
        DemoActor customer=makeActor(w,"CUSTOMER","customer");
        DemoActor reviewer=makeActor(w,"REVIEWER","reviewer");
        DemoActor recipient=makeActor(w,"CUSTOMER","recipient");
        UUID recipientAccount=UUID.randomUUID();
        db.update("INSERT INTO accounts(id,workspace_id,kind) VALUES (?,?,'CLEARING')",UUID.randomUUID(),w);
        db.update("INSERT INTO kyc_cases(id,workspace_id,customer_id,status,reference) VALUES (?,?,?,'APPROVED','DEMO-RECIPIENT')",UUID.randomUUID(),w,recipient.token().userId());
        db.update("INSERT INTO accounts(id,workspace_id,owner_id,kind) VALUES (?,?,?,'CUSTOMER')",recipientAccount,w,recipient.token().userId());
        bank.audit(new Identity(reviewer.token().userId(),w,"REVIEWER"),"DEMO_CREATED",w,"Fictional recipient pre-approved");
        return new Session(w,expires,customer,reviewer,recipient,recipientAccount);
    }
    @Transactional
    public void close(Identity actor) {
        if(!enabled) throw ApiException.missing();
        var active=db.queryForList("SELECT id FROM workspaces WHERE id=? AND expires_at>now() FOR UPDATE",UUID.class,actor.workspaceId());
        if(active.isEmpty()) throw ApiException.unauthorized();
        bank.audit(actor,"DEMO_CLOSED",actor.workspaceId(),"Temporary workspace closed");
        db.update("UPDATE workspaces SET expires_at=now() WHERE id=?",actor.workspaceId());
    }
    private DemoActor makeActor(UUID w,String role,String label) {
        UUID id=UUID.randomUUID();
        String email=label+"-"+id+"@ledgerbridge.invalid";
        String password=UUID.randomUUID().toString();
        db.update("INSERT INTO bank_users(id,workspace_id,email,password_hash,role) VALUES (?,?,?,?,?)",id,w,email,passwords.encode(password),role);
        return new DemoActor(email,password,identity.token(new Identity(id,w,role)));
    }
    // Disposable data only, never a production retention policy. Each workspace
    // is locked before deletion, so cleanup cannot race an active posting.
    @Scheduled(fixedDelay=60000)
    @Transactional
    public void cleanup() {
        if(!enabled) return;
        var expired=db.queryForList("SELECT id FROM workspaces WHERE expires_at<now()-interval '5 minutes' LIMIT 24 FOR UPDATE SKIP LOCKED",UUID.class);
        for(UUID w:expired) {
            db.update("DELETE FROM audit_entries WHERE workspace_id=?",w);
            db.update("DELETE FROM postings WHERE workspace_id=?",w);
            db.update("DELETE FROM accounts WHERE workspace_id=?",w);
            db.update("DELETE FROM kyc_cases WHERE workspace_id=?",w);
            db.update("DELETE FROM bank_users WHERE workspace_id=?",w);
            db.update("DELETE FROM workspaces WHERE id=?",w);
        }
    }
}
