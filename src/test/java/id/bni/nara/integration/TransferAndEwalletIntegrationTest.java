package id.bni.nara.integration;

import id.bni.nara.common.constants.ErrorCodeEnum;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class TransferAndEwalletIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String accessToken;

    @BeforeEach
    void setup() throws Exception {
        jdbcTemplate.update("UPDATE USER_CREDENTIALS SET pin_failed_count = 0, pin_locked_until = NULL WHERE user_id = 'usr_01'");
        jdbcTemplate.update("UPDATE ACCOUNTS SET effective_balance = 12500000 WHERE id = 'acc_01'");

        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"nara.demo@example.com","pin":"123456","deviceId":"dev-tx-01"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        accessToken = objectMapper.readTree(login.getResponse().getContentAsString())
                .path("data").path("accessToken").asString();
    }

    @AfterEach
    void restoreDemoBalance() {
        jdbcTemplate.update("UPDATE USER_CREDENTIALS SET pin_failed_count = 0, pin_locked_until = NULL WHERE user_id = 'usr_01'");
        jdbcTemplate.update("UPDATE ACCOUNTS SET effective_balance = 12500000 WHERE id = 'acc_01'");
    }

    @Test
    void recipientsCrudValidatesAliasAndSoftDeletes() throws Exception {
        // Validation rejects alias > 25 chars
        mockMvc.perform(post("/api/v1/transfers/recipients")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"aliasName":"NAMA PENERIMA YANG TERLALU PANJANG SEKALI","bankCode":"014","accountNumber":"9988776655"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCodeEnum.VALIDATION_ERROR.getCode()));

        // Create recipient -> 201 Created
        MvcResult createRes = mockMvc.perform(post("/api/v1/transfers/recipients")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"aliasName":"BUDI TEST","bankCode":"014","accountNumber":"9988776655"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.aliasName").value("BUDI TEST"))
                .andReturn();
        String rcpId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("id").asString();

        // Read saved list with search
        mockMvc.perform(get("/api/v1/transfers/recipients")
                        .param("tab", "saved")
                        .param("q", "BUDI")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(rcpId));

        // Soft delete
        mockMvc.perform(delete("/api/v1/transfers/recipients/" + rcpId)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/transfers/recipients")
                        .param("tab", "saved")
                        .param("q", "BUDI")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
    }

    @Test
    void transferEnforcesPinLockoutRequiresNewIdempotencyAndSingleUseDraft() throws Exception {
        // 1. Inquiry creates single-use draft
        MvcResult inqRes = mockMvc.perform(post("/api/v1/transfers/inquiry")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"ACCOUNT","bankCode":"022","accountNumber":"880011223344","transferMethod":"BI_FAST"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recipient.accountHolderName").value("ANDI WIJAYA"))
                .andReturn();
        String inquiryToken = objectMapper.readTree(inqRes.getResponse().getContentAsString())
                .path("data").path("inquiryToken").asString();

        String idemKey = "idem-" + UUID.randomUUID();

        // 2. Wrong PIN fails with 401 AND persists pin_failed_count=1 despite transfer rollback
        mockMvc.perform(post("/api/v1/transfers/execute")
                        .header("Authorization", "Bearer " + accessToken)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"inquiryToken":"%s","sourceAccountId":"acc_01","amount":100000,"transferMethod":"BI_FAST","purposeCode":"OTHERS","note":"Uji","pin":"999999"}
                                """.formatted(inquiryToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCodeEnum.INVALID_PIN.getCode()))
                .andExpect(jsonPath("$.error.details.remainingAttempts").value(2));

        Integer failedCount = jdbcTemplate.queryForObject(
                "SELECT pin_failed_count FROM USER_CREDENTIALS WHERE user_id = 'usr_01'", Integer.class);
        assertThat(failedCount).isEqualTo(1);

        // 3. Valid PIN executes atomically: 12,500,000 - (100,000 + 2,500) = 12,397,500
        MvcResult execRes = mockMvc.perform(post("/api/v1/transfers/execute")
                        .header("Authorization", "Bearer " + accessToken)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"inquiryToken":"%s","sourceAccountId":"acc_01","amount":100000,"transferMethod":"BI_FAST","purposeCode":"OTHERS","note":"Uji","pin":"123456"}
                                """.formatted(inquiryToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAmount").value(102500))
                .andExpect(jsonPath("$.data.sourceAccount.remainingBalance").value(12397500))
                .andReturn();
        String refId = objectMapper.readTree(execRes.getResponse().getContentAsString())
                .path("data").path("refId").asString();

        // 4. Retry with SAME Idempotency-Key returns same refId without double debit
        mockMvc.perform(post("/api/v1/transfers/execute")
                        .header("Authorization", "Bearer " + accessToken)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"inquiryToken":"%s","sourceAccountId":"acc_01","amount":100000,"transferMethod":"BI_FAST","purposeCode":"OTHERS","note":"Uji","pin":"123456"}
                                """.formatted(inquiryToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refId").value(refId));

        Long dbBalance = jdbcTemplate.queryForObject(
                "SELECT effective_balance FROM ACCOUNTS WHERE id = 'acc_01'", Long.class);
        assertThat(dbBalance).isEqualTo(12_397_500L);

        // 5. Reusing SAME inquiryToken with a DIFFERENT Idempotency-Key is rejected (single-use draft)
        mockMvc.perform(post("/api/v1/transfers/execute")
                        .header("Authorization", "Bearer " + accessToken)
                        .header("Idempotency-Key", "idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"inquiryToken":"%s","sourceAccountId":"acc_01","amount":100000,"transferMethod":"BI_FAST","purposeCode":"OTHERS","note":"Uji","pin":"123456"}
                                """.formatted(inquiryToken)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCodeEnum.DUPLICATE_TRANSACTION.getCode()));
    }

    @Test
    void concurrentTransfersWithDifferentDraftsNeverCauseRaceCondition() throws Exception {
        // Two independent drafts both trying to spend 8,000,000 from 12,500,000 balance concurrently -> only 1 can succeed!
        String tok1 = createDraft("2000000001");
        String tok2 = createDraft("2000000001");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Callable<Integer> task1 = () -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(post("/api/v1/transfers/execute")
                            .header("Authorization", "Bearer " + accessToken)
                            .header("Idempotency-Key", "conc-1-" + UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"inquiryToken":"%s","sourceAccountId":"acc_01","amount":8000000,"transferMethod":"INTERNAL","purposeCode":"OTHERS","note":"","pin":"123456"}
                                    """.formatted(tok1)))
                    .andReturn().getResponse().getStatus();
        };

        Callable<Integer> task2 = () -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(post("/api/v1/transfers/execute")
                            .header("Authorization", "Bearer " + accessToken)
                            .header("Idempotency-Key", "conc-2-" + UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"inquiryToken":"%s","sourceAccountId":"acc_01","amount":8000000,"transferMethod":"INTERNAL","purposeCode":"OTHERS","note":"","pin":"123456"}
                                    """.formatted(tok2)))
                    .andReturn().getResponse().getStatus();
        };

        Future<Integer> f1 = pool.submit(task1);
        Future<Integer> f2 = pool.submit(task2);
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();

        int s1 = f1.get(15, TimeUnit.SECONDS);
        int s2 = f2.get(15, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(java.util.List.of(s1, s2)).containsExactlyInAnyOrder(200, 422);
        Long dbBalance = jdbcTemplate.queryForObject(
                "SELECT effective_balance FROM ACCOUNTS WHERE id = 'acc_01'", Long.class);
        assertThat(dbBalance).isEqualTo(4_500_000L);
    }

    @Test
    void newRecipientTransferAppearsInRecentTabAndCurrentMonthHistory() throws Exception {
        String unknownProxy = "proxy-tidak-terdaftar-" + UUID.randomUUID() + "@example.com";
        mockMvc.perform(post("/api/v1/transfers/inquiry")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"PROXY","proxyValue":"%s","transferMethod":"BI_FAST"}
                                """.formatted(unknownProxy)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCodeEnum.RECIPIENT_NOT_FOUND.getCode()));

        String freshAcc = "77" + String.format("%08d", System.nanoTime() % 100_000_000L);
        MvcResult inqRes = mockMvc.perform(post("/api/v1/transfers/inquiry")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"ACCOUNT","bankCode":"014","accountNumber":"%s","transferMethod":"BI_FAST"}
                                """.formatted(freshAcc)))
                .andExpect(status().isOk())
                .andReturn();
        String inquiryToken = objectMapper.readTree(inqRes.getResponse().getContentAsString())
                .path("data").path("inquiryToken").asString();

        mockMvc.perform(post("/api/v1/transfers/execute")
                        .header("Authorization", "Bearer " + accessToken)
                        .header("Idempotency-Key", "idem-recent-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"inquiryToken":"%s","sourceAccountId":"acc_01","amount":75000,"transferMethod":"BI_FAST","purposeCode":"OTHERS","note":"Test history","pin":"123456"}
                                """.formatted(inquiryToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recipient.isSaved").value(false));

        MvcResult recentRes = mockMvc.perform(get("/api/v1/transfers/recipients")
                        .param("tab", "recent")
                        .param("q", freshAcc)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].accountNumber").value(freshAcc))
                .andReturn();
        String insertedRcpId = objectMapper.readTree(recentRes.getResponse().getContentAsString())
                .path("data").path("items").get(0).path("id").asString();

        String currentYm = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Jakarta")).toString();
        mockMvc.perform(get("/api/v1/transactions/history")
                        .param("month", currentYm)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].amount").value(75000));

        // Cleanup synthetic recent recipient row
        jdbcTemplate.update("DELETE FROM RECIPIENTS WHERE id = ?", insertedRcpId);
    }

    private String createDraft(String accNum) throws Exception {
        MvcResult inqRes = mockMvc.perform(post("/api/v1/transfers/inquiry")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"ACCOUNT","bankCode":"009","accountNumber":"%s","transferMethod":"INTERNAL"}
                                """.formatted(accNum)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(inqRes.getResponse().getContentAsString())
                .path("data").path("inquiryToken").asString();
    }

    private JsonNode chat(String sessionId, String message) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/assistant/chat")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of(
                                "sessionId", sessionId, "message", message, "preferredSourceAccountId", "acc_01"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
    }

    @Test
    void assistantFollowUpRevisesActiveDraftWithinSessionOnly() throws Exception {
        String session = "ses_ctx_" + UUID.randomUUID().toString().substring(0, 8);

        // 1. Initial draft: Siti 200rb (typo in the verb must still be understood)
        JsonNode first = chat(session, "trasnfer ke Siti 200rb");
        assertThat(first.path("intentType").asString()).isEqualTo("TRANSFER_INTENT");
        assertThat(first.path("payload").path("amount").asLong()).isEqualTo(200_000L);
        String firstIntentId = first.path("intentId").asString();
        String firstToken = first.path("payload").path("inquiry").path("inquiryToken").asString();

        // 2. Amount-only follow-up in the same session revises the draft
        JsonNode second = chat(session, "jadinya 500k aja deh");
        assertThat(second.path("intentType").asString()).isEqualTo("TRANSFER_INTENT");
        assertThat(second.path("payload").path("amount").asLong()).isEqualTo(500_000L);
        assertThat(second.path("payload").path("inquiry").path("recipient").path("accountHolderName").asString())
                .isEqualTo("SITI RAHMAWATI");
        assertThat(second.path("replyText").asString()).contains("Rp500.000");
        String secondIntentId = second.path("intentId").asString();

        // Old draft is cancelled, new intent is linked to the old one
        Integer cancelled = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM TRANSFER_DRAFTS WHERE intent_id = ? AND cancelled_at IS NOT NULL",
                Integer.class, firstIntentId);
        assertThat(cancelled).isEqualTo(1);
        String parent = jdbcTemplate.queryForObject(
                "SELECT parent_intent_id FROM ASSISTANT_INTENT_LOGS WHERE id = ?", String.class, secondIntentId);
        assertThat(parent).isEqualTo(firstIntentId);

        // 3. The superseded confirmation card can no longer be executed
        mockMvc.perform(post("/api/v1/transfers/execute")
                        .header("Authorization", "Bearer " + accessToken)
                        .header("Idempotency-Key", "idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"inquiryToken":"%s","sourceAccountId":"acc_01","amount":200000,"transferMethod":"INTERNAL","purposeCode":"OTHERS","note":"Uji","pin":"123456"}
                                """.formatted(firstToken)))
                .andExpect(status().is4xxClientError());
        Long balance = jdbcTemplate.queryForObject(
                "SELECT effective_balance FROM ACCOUNTS WHERE id = 'acc_01'", Long.class);
        assertThat(balance).isEqualTo(12_500_000L);

        // 4. Source-account follow-up keeps recipient and amount
        JsonNode third = chat(session, "pakai rekening bisnis aja");
        assertThat(third.path("intentType").asString()).isEqualTo("TRANSFER_INTENT");
        assertThat(third.path("payload").path("sourceAccount").path("id").asString()).isEqualTo("acc_02");
        assertThat(third.path("payload").path("amount").asLong()).isEqualTo(500_000L);

        // 5. A different session has no context to carry over
        JsonNode otherSession = chat(session + "_x", "jadinya 300k aja deh");
        assertThat(otherSession.path("intentType").asString()).isNotEqualTo("TRANSFER_INTENT");
    }

    @Test
    void assistantEdgeCasesNeverCreateUnintendedDrafts() throws Exception {
        String session = "ses_edge_" + UUID.randomUUID().toString().substring(0, 8);

        // 1. Draft, then a relative revision computed from the draft amount
        assertThat(chat(session, "transfer ke Siti 200rb").path("payload").path("amount").asLong()).isEqualTo(200_000L);
        JsonNode added = chat(session, "tambah 50rb lagi");
        assertThat(added.path("intentType").asString()).isEqualTo("TRANSFER_INTENT");
        assertThat(added.path("payload").path("amount").asLong()).isEqualTo(250_000L);
        assertThat(added.path("replyText").asString()).contains("Rp200.000 + Rp50.000 = Rp250.000");

        // 2. Small talk does not reach the model and reminds about the pending draft
        JsonNode ack = chat(session, "oke");
        assertThat(ack.path("intentType").asString()).isEqualTo("GENERAL_HELP");
        assertThat(ack.path("replyText").asString()).contains("SITI RAHMAWATI").contains("PIN");

        // 3. "gak jadi" cancels every active draft of the session
        JsonNode cancel = chat(session, "gak jadi deh");
        assertThat(cancel.path("intentType").asString()).isEqualTo("GENERAL_HELP");
        assertThat(cancel.path("replyText").asString()).contains("dibatalkan").contains("Rp250.000");
        Integer active = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM TRANSFER_DRAFTS d
                WHERE d.cancelled_at IS NULL AND d.expires_at > SYSTIMESTAMP
                  AND d.intent_id IN (SELECT l.id FROM ASSISTANT_INTENT_LOGS l WHERE l.session_id = ?)
                """, Integer.class, session);
        assertThat(active).isZero();
        assertThat(chat(session, "batal").path("replyText").asString()).contains("tidak ada draf transfer yang aktif");

        // 4. Complaint, scheduling and several amounts: answered, but no draft is created
        for (String message : java.util.List.of(
                "kemarin aku transfer ke Siti 200rb kok belum masuk",
                "besok transfer ke Siti 100rb",
                "transfer ke Siti 50rb terus isi gopay 20rb")) {
            JsonNode res = chat(session, message);
            assertThat(res.path("intentType").asString()).as(message).isIn("GENERAL_HELP", "CLARIFICATION");
            Integer drafts = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM TRANSFER_DRAFTS WHERE intent_id = ?", Integer.class,
                    res.path("intentId").asString());
            assertThat(drafts).as(message).isZero();
        }
    }

    @Test
    void typoRecipientNeedsConfirmationBeforeDraft() throws Exception {
        String session = "ses_cfm_" + UUID.randomUUID().toString().substring(0, 8);

        // 1. "sity" is not a contact: suggest SITI RAHMAWATI, no draft yet
        JsonNode suggestion = chat(session, "transfer ke sity 200rb");
        assertThat(suggestion.path("intentType").asString()).isEqualTo("DISAMBIGUATION");
        assertThat(suggestion.path("replyText").asString())
                .contains("Tidak ada nama \"sity\"").contains("SITI RAHMAWATI");
        assertThat(suggestion.path("payload").path("candidates").size()).isEqualTo(1);
        Integer drafts = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM TRANSFER_DRAFTS WHERE intent_id = ?", Integer.class,
                suggestion.path("intentId").asString());
        assertThat(drafts).isZero();

        // 2. "iya" confirms: draft with the remembered amount
        JsonNode confirmed = chat(session, "iya");
        assertThat(confirmed.path("intentType").asString()).isEqualTo("TRANSFER_INTENT");
        assertThat(confirmed.path("payload").path("amount").asLong()).isEqualTo(200_000L);
        assertThat(confirmed.path("payload").path("inquiry").path("recipient").path("accountHolderName").asString())
                .isEqualTo("SITI RAHMAWATI");

        // 3. Two "Andi" contacts: typo suggests both, "iya" asks which, the name picks one
        String session2 = session + "_b";
        JsonNode multi = chat(session2, "transfer ke anid 100rb");
        assertThat(multi.path("intentType").asString()).isEqualTo("DISAMBIGUATION");
        assertThat(multi.path("payload").path("candidates").size()).isEqualTo(2);
        assertThat(chat(session2, "iya").path("intentType").asString()).isEqualTo("DISAMBIGUATION");
        JsonNode picked = chat(session2, "yang wijaya");
        assertThat(picked.path("intentType").asString()).isEqualTo("TRANSFER_INTENT");
        assertThat(picked.path("payload").path("inquiry").path("recipient").path("accountHolderName").asString())
                .isEqualTo("ANDI WIJAYA");

        // 4. "bukan" rejects the suggestion and asks again, without a draft
        String session3 = session + "_c";
        chat(session3, "transfer ke sity 50rb");
        JsonNode rejected = chat(session3, "bukan");
        assertThat(rejected.path("intentType").asString()).isEqualTo("CLARIFICATION");
        assertThat(rejected.path("payload").isMissingNode() || rejected.path("payload").isNull()).isTrue();
    }

    @Test
    void linkEwallet_newProviderWithoutRow_createsLinkedRowThatFitsIdColumn() throws Exception {
        // A provider added from the admin web has no EWALLET_ACCOUNTS row yet: link must INSERT one.
        jdbcTemplate.update("""
                INSERT INTO EWALLET_PROVIDERS (provider_code, provider_name, aliases_csv)
                VALUES ('ITESTPAY', 'ITest Pay', 'itestpay')""");
        try {
            mockMvc.perform(post("/api/v1/ewallets/ITESTPAY/link")
                            .header("Authorization", "Bearer " + accessToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"phoneNumber":"081234567890"}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.providerCode").value("ITESTPAY"))
                    .andExpect(jsonPath("$.data.isLinked").value(true));

            String walletId = jdbcTemplate.queryForObject(
                    "SELECT id FROM EWALLET_ACCOUNTS WHERE user_id = 'usr_01' AND provider_code = 'ITESTPAY'", String.class);
            assertThat(walletId).startsWith("ew_").hasSizeLessThanOrEqualTo(36);

            // Linking again is idempotent: same row, still 200.
            mockMvc.perform(post("/api/v1/ewallets/ITESTPAY/link")
                            .header("Authorization", "Bearer " + accessToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(walletId));

            mockMvc.perform(post("/api/v1/ewallets/ITESTPAY/unlink")
                            .header("Authorization", "Bearer " + accessToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.isLinked").value(false));
        } finally {
            jdbcTemplate.update("DELETE FROM EWALLET_ACCOUNTS WHERE provider_code = 'ITESTPAY'");
            jdbcTemplate.update("DELETE FROM EWALLET_PROVIDERS WHERE provider_code = 'ITESTPAY'");
        }
    }
}
