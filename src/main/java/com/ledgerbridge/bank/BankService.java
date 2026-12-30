package com.ledgerbridge.bank;

import com.ledgerbridge.auth.Identity;
import com.ledgerbridge.web.ApiException;
import com.ledgerbridge.bank.BankModels.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;

@Service
public class BankService {
    private final JdbcTemplate db;
    private final WorkspaceScope scope;
    public BankService(JdbcTemplate db, WorkspaceScope scope) { this.db=db; this.scope=scope; }
    private static Instant date(ResultSet r,String col) throws SQLException { return r.getTimestamp(col).toInstant(); }
    private static Kyc kycRow(ResultSet r,int n) throws SQLException {
        return new Kyc(r.getObject("id",UUID.class),r.getObject("customer_id",UUID.class),r.getString("status"),r.getString("reference"),r.getInt("version"),date(r,"updated_at"));
    }
    private static Account accountRow(ResultSet r,int n) throws SQLException {
        return new Account(r.getObject("id",UUID.class),r.getObject("owner_id",UUID.class),r.getString("currency"),r.getLong("balance_minor"),date(r,"created_at"));
    }
    private static Posting postingRow(ResultSet r,int n) throws SQLException {
        return new Posting(r.getObject("id",UUID.class),r.getString("kind"),r.getObject("debit_account_id",UUID.class),r.getObject("credit_account_id",UUID.class),r.getLong("amount_minor"),date(r,"created_at"));
    }
    // All writes in one disposable workspace lock its row first, making the
    // bounded demo and expiry cleanup deterministic; independent workspaces
    // proceed concurrently. A production ledger would partition these locks.
    private void lockWorkspace(Identity actor) {
        scope.enter(actor.workspaceId());
        if (db.queryForList("SELECT id FROM workspaces WHERE id=? AND expires_at>now() FOR UPDATE",UUID.class,actor.workspaceId()).isEmpty()) {
            throw ApiException.unauthorized();
        }
    }
    @Transactional(readOnly=true)
    public Kyc myKyc(Identity actor) {
        actor.require("CUSTOMER"); scope.enter(actor.workspaceId());
        return db.query("SELECT * FROM kyc_cases WHERE workspace_id=? AND customer_id=?",BankService::kycRow,actor.workspaceId(),actor.id())
            .stream().findFirst().orElseThrow(ApiException::missing);
    }
    @Transactional
    public Kyc submit(Identity actor,KycSubmission input) {
        actor.require("CUSTOMER"); lockWorkspace(actor);
        UUID id=UUID.randomUUID();
        int changed=db.update("""
            INSERT INTO kyc_cases(id,workspace_id,customer_id,status,reference) VALUES (?,?,?,'PENDING',?)
            ON CONFLICT (workspace_id,customer_id) DO UPDATE SET status='PENDING',reference=EXCLUDED.reference,
                version=kyc_cases.version+1,updated_at=now() WHERE kyc_cases.status='REJECTED' AND kyc_cases.version<5
            """,id,actor.workspaceId(),actor.id(),input.reference());
        if (changed!=1) throw ApiException.conflict("KYC_STATE","KYC cannot be resubmitted in its current state");
        Kyc result=myKyc(actor);
        audit(actor,"KYC_SUBMITTED",result.id(),"Fictional reference submitted");
        return result;
    }
    @Transactional(readOnly=true)
    public List<Kyc> pending(Identity actor) {
        actor.require("REVIEWER"); scope.enter(actor.workspaceId());
        return db.query("SELECT * FROM kyc_cases WHERE workspace_id=? AND status='PENDING' ORDER BY updated_at,id",BankService::kycRow,actor.workspaceId());
    }
    @Transactional
    public Kyc decide(Identity actor,UUID caseId,KycDecision input) {
        actor.require("REVIEWER"); lockWorkspace(actor);
        var prior=db.query("SELECT * FROM kyc_cases WHERE workspace_id=? AND id=? FOR UPDATE",BankService::kycRow,actor.workspaceId(),caseId)
            .stream().findFirst().orElseThrow(ApiException::missing);
        if (!prior.status().equals("PENDING") || prior.version()!=input.expectedVersion())
            throw ApiException.conflict("KYC_STATE","KYC is not pending at the expected version");
        db.update("UPDATE kyc_cases SET status=?,version=version+1,updated_at=now() WHERE workspace_id=? AND id=?",input.decision().name(),actor.workspaceId(),caseId);
        audit(actor,"KYC_"+input.decision().name(),caseId,"Previous: PENDING");
        return db.query("SELECT * FROM kyc_cases WHERE workspace_id=? AND id=?",BankService::kycRow,actor.workspaceId(),caseId).getFirst();
    }
    private void requireApproved(Identity actor) {
        if (db.queryForList("SELECT id FROM kyc_cases WHERE workspace_id=? AND customer_id=? AND status='APPROVED'",UUID.class,actor.workspaceId(),actor.id()).isEmpty())
            throw ApiException.conflict("KYC_REQUIRED","Approve fictional KYC before opening an account");
    }
    @Transactional
    public Account open(Identity actor) {
        actor.require("CUSTOMER"); lockWorkspace(actor); requireApproved(actor);
        UUID id=UUID.randomUUID();
        int inserted=db.update("""
            INSERT INTO accounts(id,workspace_id,owner_id,kind) VALUES (?,?,?,'CUSTOMER')
            ON CONFLICT(workspace_id,owner_id) DO NOTHING
            """,id,actor.workspaceId(),actor.id());
        var result=accounts(actor).getFirst();
        if (inserted==1) audit(actor,"ACCOUNT_OPENED",result.id(),"USD simulated account");
        return result;
    }
    @Transactional(readOnly=true)
    public List<Account> accounts(Identity actor) {
        actor.require("CUSTOMER"); scope.enter(actor.workspaceId());
        return db.query("SELECT * FROM accounts WHERE workspace_id=? AND owner_id=? AND kind='CUSTOMER'",BankService::accountRow,actor.workspaceId(),actor.id());
    }
    private Account owned(Identity actor,UUID accountId) {
        actor.require("CUSTOMER");
        return db.query("SELECT * FROM accounts WHERE workspace_id=? AND owner_id=? AND id=? AND kind='CUSTOMER'",BankService::accountRow,actor.workspaceId(),actor.id(),accountId)
            .stream().findFirst().orElseThrow(ApiException::missing);
    }
    @Transactional(readOnly=true)
    public List<Entry> entries(Identity actor,UUID accountId) {
        scope.enter(actor.workspaceId()); owned(actor,accountId);
        return db.query("SELECT * FROM ledger_entries WHERE workspace_id=? AND account_id=? ORDER BY created_at DESC,posting_id LIMIT 100",
            (r,n)->new Entry(r.getObject("posting_id",UUID.class),r.getObject("account_id",UUID.class),r.getLong("delta_minor"),date(r,"created_at")),actor.workspaceId(),accountId);
    }
    @Transactional
    public PostingResult deposit(Identity actor,UUID accountId,long amount,String key) {
        actor.require("CUSTOMER"); lockWorkspace(actor); owned(actor,accountId); requireApproved(actor);
        var clearing=db.queryForObject("SELECT id FROM accounts WHERE workspace_id=? AND kind='CLEARING'",UUID.class,actor.workspaceId());
        return post(actor,clearing,accountId,amount,key,"DEPOSIT");
    }
    @Transactional
    public PostingResult transfer(Identity actor,UUID accountId,UUID destination,long amount,String key) {
        actor.require("CUSTOMER"); lockWorkspace(actor); owned(actor,accountId); requireApproved(actor);
        if(accountId.equals(destination)) throw ApiException.invalid("Source and destination must differ");
        if(db.queryForList("SELECT id FROM accounts WHERE workspace_id=? AND id=? AND kind='CUSTOMER'",UUID.class,actor.workspaceId(),destination).isEmpty())
            throw ApiException.missing();
        return post(actor,accountId,destination,amount,key,"TRANSFER");
    }
    static String fingerprint(String kind,UUID debit,UUID credit,long amount) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((kind+"|"+debit+"|"+credit+"|"+amount).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    private PostingResult post(Identity actor,UUID debit,UUID credit,long amount,String key,String kind) {
        if(key==null || !key.matches("[A-Za-z0-9._:-]{8,100}") || amount<1 || amount>1000000)
            throw ApiException.invalid("Use a unique 8–100 character idempotency key and a positive amount in cents");
        String fingerprint=fingerprint(kind,debit,credit,amount);
        var existing=db.query("SELECT * FROM postings WHERE workspace_id=? AND actor_id=? AND idempotency_key=?",
            BankService::postingRow,actor.workspaceId(),actor.id(),key);
        if(!existing.isEmpty()) {
            String stored=db.queryForObject("SELECT request_hash FROM postings WHERE id=?",String.class,existing.getFirst().id());
            if(!fingerprint.equals(stored)) throw ApiException.conflict("IDEMPOTENCY_CONFLICT","The key was used for a different request");
            return new PostingResult(existing.getFirst(),true);
        }
        if(db.update("UPDATE workspaces SET transaction_count=transaction_count+1 WHERE id=? AND transaction_count<100",actor.workspaceId())!=1)
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,"WORKSPACE_LIMIT","Demo transaction quota reached");
        // Conditional debit and both balance changes are in the same transaction.
        // If any subsequent insertion or constraint fails, every write rolls back.
        if(db.update("""
            UPDATE accounts SET balance_minor=balance_minor-?
            WHERE workspace_id=? AND id=? AND (kind='CLEARING' OR balance_minor>=?)
            """,amount,actor.workspaceId(),debit,amount)!=1)
            throw ApiException.conflict("INSUFFICIENT_FUNDS","Insufficient simulated balance");
        if(db.update("UPDATE accounts SET balance_minor=balance_minor+? WHERE workspace_id=? AND id=?",amount,actor.workspaceId(),credit)!=1)
            throw ApiException.missing();
        UUID id=UUID.randomUUID();
        db.update("""
            INSERT INTO postings(id,workspace_id,actor_id,debit_account_id,credit_account_id,amount_minor,kind,idempotency_key,request_hash)
            VALUES (?,?,?,?,?,?,?,?,?)
            """,id,actor.workspaceId(),actor.id(),debit,credit,amount,kind,key,fingerprint);
        audit(actor,kind+"_POSTED",id,"Amount in minor units: "+amount);
        return new PostingResult(db.query("SELECT * FROM postings WHERE workspace_id=? AND id=?",BankService::postingRow,actor.workspaceId(),id).getFirst(),false);
    }
    void audit(Identity actor,String action,UUID subject,String detail) {
        scope.enter(actor.workspaceId());
        db.update("INSERT INTO audit_entries(workspace_id,actor_id,action,subject_id,detail) VALUES (?,?,?,?,?)",actor.workspaceId(),actor.id(),action,subject,detail);
    }
    @Transactional(readOnly=true)
    public List<Audit> auditTrail(Identity actor) {
        actor.require("REVIEWER"); scope.enter(actor.workspaceId());
        return db.query("SELECT * FROM audit_entries WHERE workspace_id=? ORDER BY id DESC LIMIT 150",
            (r,n)->new Audit(r.getLong("id"),r.getObject("actor_id",UUID.class),r.getString("action"),r.getObject("subject_id",UUID.class),r.getString("detail"),date(r,"created_at")),actor.workspaceId());
    }
    @Transactional(readOnly=true)
    public List<Posting> postings(Identity actor) {
        actor.require("REVIEWER"); scope.enter(actor.workspaceId());
        return db.query("SELECT * FROM postings WHERE workspace_id=? ORDER BY created_at DESC,id DESC LIMIT 100",BankService::postingRow,actor.workspaceId());
    }
    @Transactional(readOnly=true)
    public Reconciliation reconcile(Identity actor) {
        actor.require("REVIEWER"); scope.enter(actor.workspaceId());
        return db.queryForObject("""
            WITH totals AS (SELECT account_id,SUM(delta_minor) AS net FROM ledger_entries WHERE workspace_id=? GROUP BY account_id)
            SELECT (SELECT COUNT(*) FROM postings WHERE workspace_id=?) AS posting_count,
              (SELECT COALESCE(SUM(net),0) FROM totals) AS net_minor,
              COUNT(*) FILTER (WHERE a.balance_minor<>COALESCE(t.net,0)) AS mismatched
            FROM accounts a LEFT JOIN totals t ON t.account_id=a.id WHERE a.workspace_id=?
            """,(r,n)->new Reconciliation(r.getLong("posting_count"),r.getLong("net_minor"),r.getLong("mismatched"),r.getLong("net_minor")==0&&r.getLong("mismatched")==0),
            actor.workspaceId(),actor.workspaceId(),actor.workspaceId());
    }
}
