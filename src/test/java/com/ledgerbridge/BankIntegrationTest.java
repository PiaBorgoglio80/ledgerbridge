package com.ledgerbridge;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={
    "ledgerbridge.demo-enabled=true",
    "ledgerbridge.demo-request-budget=200",
    "ledgerbridge.login-budget=200",
    "ledgerbridge.jwt-secret=test-only-signing-key-with-at-least-32-bytes",
    "spring.datasource.url=${TEST_DATABASE_URL:jdbc:postgresql://localhost:5432/ledgerbridge_test}",
    "spring.datasource.username=${TEST_DATABASE_USER:ledgerbridge}",
    "spring.datasource.password=${TEST_DATABASE_PASSWORD:ledgerbridge_test}"
})
@AutoConfigureMockMvc
class BankIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired org.springframework.security.oauth2.jwt.JwtEncoder encoder;
    @Autowired com.ledgerbridge.bank.DemoService demos;

    @BeforeEach void clearTestDb() {
        assertThat(db.queryForObject("SELECT current_database()",String.class)).isEqualTo("ledgerbridge_test");
        db.execute("TRUNCATE audit_entries,postings,accounts,kyc_cases,bank_users,workspaces RESTART IDENTITY");
    }

    private record Demo(JsonNode data) {
        String token(String role) { return data.get(role).get("token").get("accessToken").asString(); }
        String recipient() { return data.get("recipientAccountId").asString(); }
    }
    private Demo demo() throws Exception {
        return new Demo(read(mvc.perform(post("/api/demo/sessions")).andExpect(status().isOk()).andReturn()));
    }
    private JsonNode read(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsString()); }
    private MockHttpServletRequestBuilder req(MockHttpServletRequestBuilder b,String token,Object body) throws Exception {
        b.header("Authorization","Bearer "+token);
        if(body!=null)b.contentType("application/json").content(json.writeValueAsBytes(body));
        return b;
    }
    private JsonNode submit(Demo d) throws Exception {
        return read(mvc.perform(req(post("/api/kyc/submissions"),d.token("customer"),Map.of("reference","DEMO-TEST01"))).andExpect(status().isOk()).andReturn());
    }
    private String open(Demo d) throws Exception {
        JsonNode k=submit(d);
        mvc.perform(req(post("/api/kyc/reviews/"+k.get("id").asString()+"/decision"),d.token("reviewer"),Map.of("decision","APPROVED","expectedVersion",1))).andExpect(status().isOk());
        return read(mvc.perform(req(post("/api/accounts"),d.token("customer"),null)).andExpect(status().isOk()).andReturn()).get("id").asString();
    }
    private JsonNode deposit(Demo d,String account,int cents,String key) throws Exception {
        return read(mvc.perform(req(post("/api/accounts/"+account+"/deposits"),d.token("customer"),Map.of("amountMinor",cents)).header("Idempotency-Key",key)).andExpect(status().isOk()).andReturn());
    }
    private MockHttpServletRequestBuilder transfer(Demo d,String account,String dest,int cents,String key) throws Exception {
        return req(post("/api/accounts/"+account+"/transfers"),d.token("customer"),Map.of("destinationAccountId",dest,"amountMinor",cents)).header("Idempotency-Key",key);
    }
    private long balance(Demo d,String role) throws Exception {
        return read(mvc.perform(req(get("/api/accounts"),d.token(role),null)).andExpect(status().isOk()).andReturn()).get(0).get("balanceMinor").asLong();
    }

    @Test void kycGateRoleAndVersion() throws Exception {
        Demo d=demo();
        mvc.perform(req(post("/api/accounts"),d.token("customer"),null)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("KYC_REQUIRED"));
        JsonNode k=submit(d);String path="/api/kyc/reviews/"+k.get("id").asString()+"/decision";
        mvc.perform(req(post(path),d.token("customer"),Map.of("decision","APPROVED","expectedVersion",1))).andExpect(status().isForbidden());
        mvc.perform(req(post(path),d.token("reviewer"),Map.of("decision","APPROVED","expectedVersion",2))).andExpect(status().isConflict());
        mvc.perform(req(post(path),d.token("reviewer"),Map.of("decision","APPROVED","expectedVersion",1))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        mvc.perform(req(post("/api/accounts"),d.token("customer"),null)).andExpect(status().isOk());
        mvc.perform(req(post("/api/accounts"),d.token("customer"),null)).andExpect(status().isOk());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM accounts WHERE kind='CUSTOMER'",Long.class)).isEqualTo(2L);
    }
    @Test void doubleEntryAndReplayAreAtomic() throws Exception {
        Demo d=demo();String a=open(d);
        deposit(d,a,25000,"deposit-001");
        JsonNode t=read(mvc.perform(transfer(d,a,d.recipient(),7500,"transfer-001")).andExpect(status().isOk()).andExpect(jsonPath("$.replayed").value(false)).andReturn());
        mvc.perform(transfer(d,a,d.recipient(),7500,"transfer-001")).andExpect(status().isOk())
            .andExpect(jsonPath("$.replayed").value(true)).andExpect(jsonPath("$.posting.id").value(t.get("posting").get("id").asString()));
        mvc.perform(transfer(d,a,d.recipient(),7501,"transfer-001")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
        assertThat(balance(d,"customer")).isEqualTo(17500);
        assertThat(balance(d,"recipient")).isEqualTo(7500);
        mvc.perform(req(get("/api/reconciliation"),d.token("reviewer"),null)).andExpect(status().isOk())
            .andExpect(jsonPath("$.postingCount").value(2)).andExpect(jsonPath("$.netLedgerMinor").value(0)).andExpect(jsonPath("$.balanced").value(true));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ledger_entries",Long.class)).isEqualTo(4L);
        mvc.perform(req(get("/api/audit"),d.token("reviewer"),null)).andExpect(status().isOk()).andExpect(jsonPath("$[0].action").value("TRANSFER_POSTED"));
    }
    @Test void insufficientFundsRollbackAndValidation() throws Exception {
        Demo d=demo();String a=open(d);deposit(d,a,10000,"deposit-002");
        mvc.perform(transfer(d,a,d.recipient(),11000,"transfer-002")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));
        mvc.perform(transfer(d,a,d.recipient(),-5,"transfer-003")).andExpect(status().isBadRequest());
        mvc.perform(transfer(d,a,a,10,"transfer-004")).andExpect(status().isBadRequest());
        assertThat(balance(d,"customer")).isEqualTo(10000);
        assertThat(balance(d,"recipient")).isZero();
        assertThat(db.queryForObject("SELECT transaction_count FROM workspaces",Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM postings",Long.class)).isEqualTo(1L);
    }
    @Test void concurrentTransfersCannotOverdraw() throws Exception {
        Demo d=demo();String a=open(d);deposit(d,a,10000,"deposit-003");
        try(var pool=Executors.newFixedThreadPool(2)){
            CountDownLatch go=new CountDownLatch(1);
            Future<Integer> first=pool.submit(()->{go.await();return mvc.perform(transfer(d,a,d.recipient(),7000,"concurrent-one")).andReturn().getResponse().getStatus();});
            Future<Integer> second=pool.submit(()->{go.await();return mvc.perform(transfer(d,a,d.recipient(),7000,"concurrent-two")).andReturn().getResponse().getStatus();});
            go.countDown();
            assertThat(List.of(first.get(10,TimeUnit.SECONDS),second.get(10,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
        }
        assertThat(balance(d,"customer")).isEqualTo(3000);
        assertThat(balance(d,"recipient")).isEqualTo(7000);
    }
    @Test void concurrentRetriesPostExactlyOnce() throws Exception {
        Demo d=demo();String a=open(d);deposit(d,a,10000,"deposit-004");
        try(var pool=Executors.newFixedThreadPool(2)){
            CountDownLatch go=new CountDownLatch(1);
            var first=pool.submit(()->{go.await();return read(mvc.perform(transfer(d,a,d.recipient(),5000,"same-key-001")).andExpect(status().isOk()).andReturn());});
            var second=pool.submit(()->{go.await();return read(mvc.perform(transfer(d,a,d.recipient(),5000,"same-key-001")).andExpect(status().isOk()).andReturn());});
            go.countDown();JsonNode x=first.get(10,TimeUnit.SECONDS),y=second.get(10,TimeUnit.SECONDS);
            assertThat(x.get("posting").get("id")).isEqualTo(y.get("posting").get("id"));
            assertThat(List.of(x.get("replayed").asBoolean(),y.get("replayed").asBoolean())).containsExactlyInAnyOrder(true,false);
        }
        assertThat(balance(d,"customer")).isEqualTo(5000);
    }
    @Test void isolationAndAuthentication() throws Exception {
        Demo d=demo(),other=demo();String a=open(d);deposit(d,a,10000,"deposit-005");
        mvc.perform(get("/api/accounts")).andExpect(status().isUnauthorized());
        mvc.perform(req(get("/api/audit"),d.token("customer"),null)).andExpect(status().isForbidden());
        mvc.perform(req(get("/api/accounts/"+a+"/ledger"),other.token("customer"),null)).andExpect(status().isNotFound());
        mvc.perform(transfer(d,a,other.recipient(),100,"cross-workspace")).andExpect(status().isNotFound());
        mvc.perform(req(get("/api/reconciliation"),other.token("reviewer"),null)).andExpect(status().isOk()).andExpect(jsonPath("$.postingCount").value(0));
        var actor=d.data().get("customer");
        mvc.perform(post("/api/auth/login").contentType("application/json").content(json.writeValueAsBytes(Map.of("email",actor.get("email").asString(),"password",actor.get("password").asString())))).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("CUSTOMER"));
        db.update("UPDATE workspaces SET expires_at=now()-interval '1 second' WHERE id=?",UUID.fromString(d.data.get("workspaceId").asString()));
        mvc.perform(req(get("/api/accounts"),d.token("customer"),null)).andExpect(status().isUnauthorized());
    }
    @Test void openApiAndGuideAvailable() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"));
        mvc.perform(get("/index.html")).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Guided walkthrough")));
    }

    @Test void malformedAmountsAndRequestBodyAreRejected() throws Exception {
        Demo d=demo();String a=open(d);
        String path="/api/accounts/"+a+"/deposits";
        for(String body:List.of("{\"amountMinor\":12.9}","{\"amountMinor\":\"12\"}","{\"amountMinor\":10,\"amountMinor\":20}","{\"amountMinor\":10} {}"))
            mvc.perform(post(path).header("Authorization","Bearer "+d.token("customer")).header("Idempotency-Key","bad-amount-01").contentType("application/json").content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST")).andExpect(jsonPath("$.requestId").isNotEmpty());
        mvc.perform(post(path).header("Authorization","Bearer "+d.token("customer")).contentType("application/json").content(" ".repeat(8193)))
            .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"));
        mvc.perform(post(path).header("Authorization","Bearer "+d.token("customer")).contentType("text/plain").content("100"))
            .andExpect(status().isUnsupportedMediaType());
        assertThat(balance(d,"customer")).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM postings",Long.class)).isZero();
    }
    @Test void jwtAudienceAndExactExpiryAndHeaders() throws Exception {
        Demo d=demo();
        var now=java.time.Instant.now();
        var user=d.data().get("customer").get("token").get("userId").asString();
        var jwtHeader=org.springframework.security.oauth2.jwt.JwsHeader.with(org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256).build();
        for(var claims : List.of(
            org.springframework.security.oauth2.jwt.JwtClaimsSet.builder().issuer("ledgerbridge").subject(user).audience(List.of("another-api")).issuedAt(now.minusSeconds(5)).expiresAt(now.plusSeconds(60)).build(),
            org.springframework.security.oauth2.jwt.JwtClaimsSet.builder().issuer("ledgerbridge").subject(user).audience(List.of("ledgerbridge-api")).issuedAt(now.minusSeconds(60)).expiresAt(now.minusSeconds(2)).build()
        )){
            String token=encoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(jwtHeader,claims)).getTokenValue();
            mvc.perform(req(get("/api/accounts"),token,null)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }
        var response=mvc.perform(get("/api/accounts")).andExpect(status().isUnauthorized()).andExpect(header().exists("X-Request-Id")).andReturn().getResponse();
        assertThat(json.readTree(response.getContentAsString()).get("requestId").asString()).isEqualTo(response.getHeader("X-Request-Id"));
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(header().exists("Content-Security-Policy")).andExpect(header().string("X-Content-Type-Options","nosniff"));
    }
    @Test void historyGuardAndDemoClose() throws Exception {
        Demo d=demo();String a=open(d);deposit(d,a,5000,"guard-deposit");
        UUID w=UUID.fromString(d.data().get("workspaceId").asString());
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
            ()->db.update("UPDATE postings SET amount_minor=1 WHERE workspace_id=?",w));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
            ()->db.update("DELETE FROM audit_entries WHERE workspace_id=?",w));
        // Existing rows and foreign keys do not allow a customer-to-customer
        // posting to be mislabelled as a deposit.
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
            ()->db.update("""
                INSERT INTO postings(id,workspace_id,actor_id,debit_account_id,credit_account_id,amount_minor,kind,idempotency_key,request_hash)
                VALUES (?,?,?,?,?,1,'DEPOSIT','fake-deposit',?)
                """,UUID.randomUUID(),w,UUID.fromString(d.data().get("customer").get("token").get("userId").asString()),
                UUID.fromString(a),UUID.fromString(d.recipient()),"a".repeat(64)));
        mvc.perform(req(get("/api/ledger/postings"),d.token("reviewer"),null)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(req(get("/api/ledger/postings"),d.token("customer"),null)).andExpect(status().isForbidden());
        mvc.perform(req(delete("/api/demo/sessions/current"),d.token("customer"),null)).andExpect(status().isNoContent());
        mvc.perform(req(get("/api/accounts"),d.token("customer"),null)).andExpect(status().isUnauthorized());
        mvc.perform(req(get("/api/audit"),d.token("reviewer"),null)).andExpect(status().isUnauthorized());
    }
    @Test void detectsBalanceTampering() throws Exception {
        Demo d=demo();String a=open(d);deposit(d,a,1000,"reconcile-guard");
        db.update("UPDATE accounts SET balance_minor=balance_minor+1 WHERE id=?",UUID.fromString(a));
        mvc.perform(req(get("/api/reconciliation"),d.token("reviewer"),null)).andExpect(status().isOk())
            .andExpect(jsonPath("$.balanced").value(false)).andExpect(jsonPath("$.mismatchedAccounts").value(1));
    }

    @Test void expiredHistoryIsPurgedOnlyAfterGrace() throws Exception {
        Demo d=demo();String a=open(d);deposit(d,a,5000,"purge-guard");
        UUID w=UUID.fromString(d.data().get("workspaceId").asString());
        db.update("UPDATE workspaces SET expires_at=now()-interval '1 minute' WHERE id=?",w);
        demos.cleanup();
        assertThat(db.queryForObject("SELECT count(*) FROM postings WHERE workspace_id=?",Long.class,w)).isEqualTo(1L);
        db.update("UPDATE workspaces SET expires_at=now()-interval '6 minutes' WHERE id=?",w);
        demos.cleanup();
        assertThat(db.queryForObject("SELECT count(*) FROM workspaces WHERE id=?",Long.class,w)).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM postings WHERE workspace_id=?",Long.class,w)).isZero();
    }
}
