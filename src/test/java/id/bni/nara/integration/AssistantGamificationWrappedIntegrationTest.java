package id.bni.nara.integration;

import id.bni.nara.common.constants.ErrorCodeEnum;
import id.bni.nara.common.util.WibTimeUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Comparator;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Consent gate is off by default; turn it on here so step 3 still covers the Privacy Vault block.
@SpringBootTest(properties = "nara.privacy.wrapped-consent-gate=true")
@AutoConfigureMockMvc
class AssistantGamificationWrappedIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String customerToken;
    private String adminToken;

    @BeforeEach
    void loginBoth() throws Exception {
        jdbcTemplate.update("UPDATE USER_CREDENTIALS SET pin_failed_count = 0, pin_locked_until = NULL WHERE user_id = 'usr_01'");
        jdbcTemplate.update("UPDATE ACCOUNTS SET effective_balance = 12500000 WHERE id = 'acc_01'");
        jdbcTemplate.update("UPDATE USER_PRIVACY_CONSENTS SET allow_anomaly_analysis = 1, allow_wrapped_analytics = 1, allow_quest_personalization = 1 WHERE user_id = 'usr_01'");
        // The dev DB is shared with manual app runs, so put gamification back to the seed state before asserting on it.
        resetGamificationToSeed();

        MvcResult custRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"nara.demo@example.com","pin":"123456","deviceId":"dev-ai-01"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        customerToken = objectMapper.readTree(custRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asString();

        MvcResult adminRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"admin.bni@example.com","pin":"654321","deviceId":"dev-admin-01"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        adminToken = objectMapper.readTree(adminRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asString();
    }

    @AfterEach
    void restore() {
        jdbcTemplate.update("UPDATE ACCOUNTS SET effective_balance = 12500000 WHERE id = 'acc_01'");
        jdbcTemplate.update("UPDATE EWALLET_ACCOUNTS SET cached_balance = 150000 WHERE id = 'tb_gopay_01'");
        jdbcTemplate.update("UPDATE USER_PRIVACY_CONSENTS SET allow_anomaly_analysis = 1, allow_wrapped_analytics = 1, allow_quest_personalization = 1 WHERE user_id = 'usr_01'");
        resetGamificationToSeed();
    }

    /** Mirrors R__demo_seed.sql for usr_01's quests, quest vouchers, initially locked badges and RPG profile. */
    private void resetGamificationToSeed() {
        jdbcTemplate.update("DELETE FROM USER_VOUCHERS WHERE user_id = 'usr_01' AND source_quest_id IN ('q_food_01', 'q_shop_01', 'q_daily_s5')");
        jdbcTemplate.update("UPDATE USER_QUESTS SET status = 'OFFERED', claimed_at = NULL, current_spend = 185000, current_count = 0, expires_at = SYSTIMESTAMP + INTERVAL '7' DAY WHERE id = 'q_food_01'");
        jdbcTemplate.update("UPDATE USER_QUESTS SET status = 'OFFERED', claimed_at = NULL, current_spend = 120000, current_count = 0, expires_at = SYSTIMESTAMP + INTERVAL '7' DAY WHERE id = 'q_shop_01'");
        jdbcTemplate.update("UPDATE USER_QUESTS SET status = 'ACTIVE', claimed_at = NULL, current_spend = 0, current_count = 3, expires_at = SYSTIMESTAMP + INTERVAL '7' DAY WHERE id = 'q_daily_s5'");
        jdbcTemplate.update("UPDATE USER_BADGES SET progress_current = 0, is_unlocked = 0, unlocked_at = NULL WHERE user_id = 'usr_01' AND badge_code IN ('bdg_food', 'bdg_shop', 'bdg_split', 'bdg_voucher')");
        jdbcTemplate.update("UPDATE RPG_PROFILES SET rpg_level = 3, xp = 320, next_level_xp = 500, pinned_badge_ids_json = '[\"bdg_starter\",\"bdg_investor\",\"bdg_bifast\"]' WHERE user_id = 'usr_01'");
    }

    /**
     * Independent SQL oracle for the >= 20% anomaly rule: current-period DEBIT per category vs
     * CATEGORY_MONTHLY_BASELINES. Ledger entries are append-only, so earlier runs keep adding transfers and
     * top-ups to this month; the expectation is derived from the data rather than hardcoded to one category.
     */
    private Map<String, Double> qualifyingAnomalyPctByCategory(String period) {
        // Baseline = monthly average over the previous 4 months of ledger history (months with any spend);
        // the stored CATEGORY_MONTHLY_BASELINES row only fills categories without history.
        YearMonth ym = YearMonth.parse(period);
        String from = ym.minusMonths(4).toString();
        String to = ym.minusMonths(1).toString();
        Map<String, Double> pctByCategory = new HashMap<>();
        jdbcTemplate.query("""
                SELECT c.category_code,
                       ROUND((c.curr_amt - COALESCE(h.avg_amt, b.baseline_avg_amount)) * 100
                             / COALESCE(h.avg_amt, b.baseline_avg_amount), 1) AS pct
                FROM (SELECT category_code, SUM(amount) AS curr_amt
                      FROM v_all_transactions
                      WHERE user_id = 'usr_01' AND period_ym = ? AND entry_type = 'DEBIT'
                      GROUP BY category_code) c
                LEFT JOIN (SELECT category_code,
                                  ROUND(SUM(amount) / (SELECT COUNT(DISTINCT period_ym) FROM v_all_transactions
                                                       WHERE user_id = 'usr_01' AND entry_type = 'DEBIT'
                                                         AND period_ym BETWEEN ? AND ?), 0) AS avg_amt
                           FROM v_all_transactions
                           WHERE user_id = 'usr_01' AND entry_type = 'DEBIT' AND period_ym BETWEEN ? AND ?
                           GROUP BY category_code) h ON h.category_code = c.category_code
                LEFT JOIN CATEGORY_MONTHLY_BASELINES b
                  ON b.user_id = 'usr_01' AND b.category_code = c.category_code
                WHERE COALESCE(h.avg_amt, b.baseline_avg_amount) > 0
                """,
                rs -> {
                    double pct = rs.getBigDecimal("pct").doubleValue();
                    if (pct >= 20.0) {
                        pctByCategory.put(rs.getString("category_code"), pct);
                    }
                },
                period, from, to, from, to);
        return pctByCategory;
    }

    @Test
    void assistantCoversFourTransferSafetyGuardsEwalletTopupMutationAnomalyAndVoiceValidation() throws Exception {
        // 1. Disambiguation (2 contacts named Andi: CIMB 3344 & BNI 0005)
        mockMvc.perform(post("/api/v1/assistant/chat")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"ses_it_01","message":"Transfer ke Andi 500rb"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.intentType").value("DISAMBIGUATION"))
                .andExpect(jsonPath("$.data.payload.candidates.length()").value(2));

        // 2. Not Found
        mockMvc.perform(post("/api/v1/assistant/chat")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"ses_it_01","message":"Transfer ke Zinedine 100rb"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.intentType").value("NOT_FOUND"));

        // 3. Insufficient Balance (using acc_03 with Rp0)
        mockMvc.perform(post("/api/v1/assistant/chat")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"ses_it_01","message":"Transfer ke Siti 200rb","preferredSourceAccountId":"acc_03"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.intentType").value("INSUFFICIENT_BALANCE"))
                .andExpect(jsonPath("$.data.payload.alternativeSources[0].id").value("acc_01"));

        // 4. Extreme Amount Warning (> 5x average) on Siti
        mockMvc.perform(post("/api/v1/assistant/chat")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"ses_it_01","message":"Transfer ke Siti 11jt","preferredSourceAccountId":"acc_01"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.intentType").value("TRANSFER_INTENT"))
                .andExpect(jsonPath("$.data.payload.isExtremeAmount").value(true));

        // 5. E-Wallet Top-Up Draft + Execute (GoPay 50rb + admin 1.500)
        MvcResult ewRes = mockMvc.perform(post("/api/v1/assistant/chat")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"ses_it_01","message":"Isi GoPay nomor biasa 50rb"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.intentType").value("TOPUP_BILL_INTENT"))
                .andReturn();
        JsonNode ewJson = objectMapper.readTree(ewRes.getResponse().getContentAsString()).path("data");
        String ewToken = ewJson.path("payload").path("inquiryToken").asString();
        String ewIntentId = ewJson.path("intentId").asString();

        mockMvc.perform(post("/api/v1/assistant/topup-bill/execute")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "ew-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"intentId":"%s","inquiryToken":"%s","optionId":"tb_gopay_01","sourceAccountId":"acc_01","amount":50000,"pin":"123456"}
                                """.formatted(ewIntentId, ewToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAmount").value(51500))
                .andExpect(jsonPath("$.data.sourceAccount.remainingBalance").value(12448500));

        // 6. Deterministic Mutation Query: Rp0 when empty & real sum when present
        mockMvc.perform(post("/api/v1/assistant/chat")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"ses_it_01","message":"Pengeluaran tiket pesawat bulan lalu habis berapa?"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.intentType").value("MUTATION_QUERY"))
                .andExpect(jsonPath("$.data.payload.totalAmount").value(0));

        // 6b. Mutation query that finds rows: the native view query must map created_at (TIMESTAMP WITH TIME ZONE).
        MvcResult mutationRes = mockMvc.perform(post("/api/v1/assistant/chat")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"ses_it_01","message":"mutasi bulan ini"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.intentType").value("MUTATION_QUERY"))
                .andReturn();
        JsonNode topTransactions = objectMapper.readTree(mutationRes.getResponse().getContentAsString())
                .path("data").path("payload").path("topTransactions");
        assertThat(topTransactions.size()).isPositive();
        JsonNode newestTx = topTransactions.get(0);
        OffsetDateTime newestCreatedAt = jdbcTemplate.queryForObject(
                "SELECT created_at FROM v_all_transactions WHERE ledger_entry_id = ?",
                OffsetDateTime.class, Long.parseLong(newestTx.path("id").asString().substring("tx_".length())));
        assertThat(newestTx.path("date").asString()).isEqualTo(WibTimeUtil.toIsoWib(newestCreatedAt));

        // 7. Spending Anomaly >= 20%: top 3 qualifying categories by increase, matching the SQL oracle
        MvcResult anomalyRes = mockMvc.perform(post("/api/v1/assistant/chat")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"ses_it_01","message":"Kenapa pengeluaran bulan ini bengkak?"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.intentType").value("SPENDING_ANOMALY"))
                .andReturn();
        Map<String, Double> qualifying = qualifyingAnomalyPctByCategory(WibTimeUtil.currentPeriodYm());
        List<JsonNode> anomalies = objectMapper.readTree(anomalyRes.getResponse().getContentAsString())
                .path("data").path("payload").path("anomalies").valueStream().toList();
        for (JsonNode item : anomalies) {
            assertThat(qualifying).containsEntry(item.path("categoryCode").asString(), item.path("increasePercentage").asDouble());
        }
        // Compare percentages rather than codes so a tie at the 3rd slot cannot make the test flaky.
        List<Double> expectedTopPcts = qualifying.values().stream().sorted(Comparator.reverseOrder()).limit(3).toList();
        assertThat(anomalies.stream().map(a -> a.path("increasePercentage").asDouble()).toList())
                .containsExactlyElementsOf(expectedTopPcts);

        // 8. Empty voice upload fails cleanly with 400 VALIDATION_ERROR
        MockMultipartFile emptyAudio = new MockMultipartFile("audio", "empty.m4a", "audio/m4a", new byte[0]);
        mockMvc.perform(multipart("/api/v1/assistant/voice/transcribe")
                        .file(emptyAudio)
                        .param("sessionId", "ses_it_01")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCodeEnum.VALIDATION_ERROR.getCode()));

        // 9. Admin AI routing metrics sees Tier-0 Gateway requests
        mockMvc.perform(get("/api/v1/admin/ai/routing-metrics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAiRequests").isNumber());
    }

    @Test
    void insightsHistoryWrappedPrivacyAndDualTrackQuestsWorkEndToEnd() throws Exception {
        // 1. Insights Recap & Category Drilldown (2026-11)
        mockMvc.perform(get("/api/v1/insights/recap")
                        .param("period", "2026-11")
                        .param("type", "EXPENSE")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalExpense").value(8000000));

        mockMvc.perform(get("/api/v1/transactions/history")
                        .param("month", "2026-11")
                        .param("statuses", "SUCCESS")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isArray());

        // 2. wondr Wrapped 2026-11
        mockMvc.perform(get("/api/v1/assistant/wrapped")
                        .param("period", "2026-11")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.topCategory.code").value("OUTGOING_TRANSFER"));

        // 3. Privacy Vault UU PDP toggles restrict Wrapped when turned off
        mockMvc.perform(put("/api/v1/assistant/privacy")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allowWrappedAnalytics\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowWrappedAnalytics").value(false));

        mockMvc.perform(get("/api/v1/assistant/wrapped")
                        .param("period", "2026-11")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        // Restore privacy consent
        mockMvc.perform(put("/api/v1/assistant/privacy")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allowWrappedAnalytics\":true}"))
                .andExpect(status().isOk());

        // 4. Dual-Track Quest: accept q_food_01 & pin 3 unlocked badges validation
        mockMvc.perform(post("/api/v1/assistant/quests/q_food_01/accept")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        // Attempting to pin 4 badges fails with 400 VALIDATION_ERROR
        mockMvc.perform(put("/api/v1/assistant/profile/badges")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pinnedBadgeIds\":[\"bdg_starter\",\"bdg_investor\",\"bdg_bifast\",\"bdg_food\"]}"))
                .andExpect(status().isBadRequest());

        // Attempting to pin a locked badge fails with 400 VALIDATION_ERROR
        mockMvc.perform(put("/api/v1/assistant/profile/badges")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pinnedBadgeIds\":[\"bdg_food\"]}"))
                .andExpect(status().isBadRequest());

        // Claim Dual-Track ACTION_COUNT quest (q_daily_s5: 3/3 completed) -> +150 XP +25 badge XP = 495 XP, unlocks bdg_voucher & creates voucher
        mockMvc.perform(post("/api/v1/assistant/quests/q_daily_s5/claim")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.profile.xp").value(495));

        // Second claim fails with 409 DUPLICATE_TRANSACTION (anti double-claim)
        mockMvc.perform(post("/api/v1/assistant/quests/q_daily_s5/claim")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCodeEnum.DUPLICATE_TRANSACTION.getCode()));

        // 5. SPEND_CAP pays out only after its period: q_food_01 was just accepted (Rp185rb of Rp300rb) -> 422
        mockMvc.perform(post("/api/v1/assistant/quests/q_food_01/claim")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.error.message").value(containsString("setelah periodenya berakhir")));

        // A SPEND_CAP whose period is over and stayed under the cap is claimable (a 2020 window has no ledger rows)
        jdbcTemplate.update("UPDATE USER_QUESTS SET status = 'ACTIVE', created_at = TIMESTAMP '2020-01-01 00:00:00 +07:00', "
                + "expires_at = TIMESTAMP '2020-01-08 00:00:00 +07:00' WHERE id = 'q_shop_01'");
        mockMvc.perform(get("/api/v1/assistant/rewards")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quests[?(@.id == 'q_shop_01')].claimable").value(true))
                .andExpect(jsonPath("$.data.quests[?(@.id == 'q_food_01')].claimable").value(false));
        // 495 XP + 150 + 25 (bdg_shop) = 670 >= 500 -> level 4 with 170 XP
        mockMvc.perform(post("/api/v1/assistant/quests/q_shop_01/claim")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.profile.level").value(4))
                .andExpect(jsonPath("$.data.profile.xp").value(170));
    }
}
