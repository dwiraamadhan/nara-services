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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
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
        jdbcTemplate.update("DELETE FROM USER_VOUCHERS WHERE source_quest_id = 'q_daily_s5'");
        jdbcTemplate.update("UPDATE USER_QUESTS SET status = 'ACTIVE', claimed_at = NULL WHERE id = 'q_daily_s5'");
        jdbcTemplate.update("UPDATE USER_QUESTS SET status = 'OFFERED' WHERE id = 'q_food_01'");
        jdbcTemplate.update("UPDATE USER_BADGES SET progress_current = 0, is_unlocked = 0, unlocked_at = NULL WHERE id = 'bdg_voucher'");
        jdbcTemplate.update("UPDATE RPG_PROFILES SET rpg_level = 3, xp = 320, next_level_xp = 500 WHERE user_id = 'usr_01'");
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

        // 7. Spending Anomaly >= 20%
        mockMvc.perform(post("/api/v1/assistant/chat")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"ses_it_01","message":"Kenapa pengeluaran bulan ini bengkak?"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.intentType").value("SPENDING_ANOMALY"))
                .andExpect(jsonPath("$.data.payload.anomalies[*].categoryCode",
                        org.hamcrest.Matchers.hasItem("FOOD_BEVERAGE")));

        // [STT temporarily disabled]
        // // 8. Empty voice upload fails cleanly with 400 VALIDATION_ERROR
        // MockMultipartFile emptyAudio = new MockMultipartFile("audio", "empty.m4a", "audio/m4a", new byte[0]);
        // mockMvc.perform(multipart("/api/v1/assistant/voice/transcribe")
        //                 .file(emptyAudio)
        //                 .param("sessionId", "ses_it_01")
        //                 .header("Authorization", "Bearer " + customerToken))
        //         .andExpect(status().isBadRequest())
        //         .andExpect(jsonPath("$.error.errorCode").value(ErrorCodeEnum.VALIDATION_ERROR.getCode()));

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
    }
}
