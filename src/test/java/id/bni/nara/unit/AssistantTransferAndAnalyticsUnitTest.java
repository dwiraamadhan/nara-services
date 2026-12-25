package id.bni.nara.unit;

import id.bni.nara.module.assistant.ai.AiProviderRouter;
import id.bni.nara.module.assistant.ai.OnnxLocalNluProvider;
import id.bni.nara.module.accounts.mapper.AccountMapper;
import id.bni.nara.module.accounts.model.constants.AccountStatusEnum;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.assistant.mapper.AssistantMapper;
import id.bni.nara.module.assistant.model.constants.AssistantGamificationStatusEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIdPrefixEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentOutcomeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantReplyMessageEnum;
import id.bni.nara.module.assistant.model.dto.internal.ActiveDraft;
import id.bni.nara.module.assistant.model.dto.internal.FollowUpSlots;
import id.bni.nara.module.assistant.model.dto.request.AssistantChatRequest;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.model.dto.response.AssistantDisambiguationPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantInsufficientBalancePayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantMutationQueryPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantQuestProgressPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantSpendingAnomalyPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantTransferPayload;
import id.bni.nara.module.assistant.model.entity.CategoryMonthlyBaseline;
import id.bni.nara.module.assistant.parser.RecipientSlotResolver;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedMutationCriteria;
import id.bni.nara.module.assistant.repository.CategoryMonthlyBaselineRepository;
import id.bni.nara.module.assistant.service.AssistantAnalyticsService;
import id.bni.nara.module.assistant.service.AssistantTransferService;
import id.bni.nara.module.assistant.validator.TransferAmountRiskEvaluator;
import id.bni.nara.module.gamification.model.dto.response.AssistantRpgProfileDto;
import id.bni.nara.module.gamification.model.dto.response.BadgeItemDto;
import id.bni.nara.module.gamification.model.dto.response.FinancialClassDto;
import id.bni.nara.module.gamification.model.dto.response.QuestItemDto;
import id.bni.nara.module.gamification.model.dto.response.RewardsWalletDataDto;
import id.bni.nara.module.gamification.model.dto.response.VoucherItemDto;
import id.bni.nara.module.gamification.service.GamificationService;
import id.bni.nara.module.insights.model.dto.response.CategoryTransactionItemDto;
import id.bni.nara.module.privacy.service.PrivacyService;
import id.bni.nara.module.transactions.model.constants.LedgerCategoryCodeEnum;
import id.bni.nara.module.transactions.model.constants.LedgerEntryStatusEnum;
import id.bni.nara.module.transactions.model.constants.LedgerEntryTypeEnum;
import id.bni.nara.module.transactions.repository.AccountLedgerEntryRepository;
import id.bni.nara.module.transactions.repository.projection.CategorySpendTotalProjection;
import id.bni.nara.module.transactions.repository.projection.MutationAggregateProjection;
import id.bni.nara.module.transactions.repository.projection.MutationTransactionProjection;
import id.bni.nara.module.transfers.model.dto.response.TransferInquiryDataDto;
import id.bni.nara.module.transfers.repository.RecipientRepository;
import id.bni.nara.module.transfers.repository.projection.RecipientWithBankProjection;
import id.bni.nara.module.transfers.service.TransfersService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import id.bni.nara.common.util.WibTimeUtil;
import java.time.YearMonth;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssistantTransferAndAnalyticsUnitTest {

    @Mock
    private RecipientRepository recipientRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private AccountLedgerEntryRepository accountLedgerEntryRepository;
    @Mock
    private RecipientSlotResolver recipientSlotResolver;
    @Mock
    private TransfersService transfersService;
    @Mock
    private CategoryMonthlyBaselineRepository categoryMonthlyBaselineRepository;
    @Mock
    private PrivacyService privacyService;
    @Mock
    private GamificationService gamificationService;
    @Mock
    private AiProviderRouter aiProviderRouter;

    private AssistantTransferService assistantTransferService;
    private AssistantAnalyticsService assistantAnalyticsService;

    @BeforeEach
    void setUp() {
        AssistantMapper assistantMapper = new AssistantMapper(new AccountMapper());
        TransferAmountRiskEvaluator transferAmountRiskEvaluator =
                new TransferAmountRiskEvaluator(accountLedgerEntryRepository);
        assistantTransferService = new AssistantTransferService(
                recipientRepository,
                accountRepository,
                recipientSlotResolver,
                transfersService,
                transferAmountRiskEvaluator,
                assistantMapper,
                aiProviderRouter
        );
        assistantAnalyticsService = new AssistantAnalyticsService(
                accountLedgerEntryRepository,
                categoryMonthlyBaselineRepository,
                privacyService,
                gamificationService,
                assistantMapper
        );
    }

    @Test
    void handleTransferIntent_asksOnlyForTheMissingSlotAndRemembersIt() {
        RecipientWithBankProjection moci = mockRecipient("rcp_09", "Moci", "Moci Lestari", "009", "BNI", "1122334455");
        when(recipientRepository.searchActiveRecipientsWithBank("usr_01", "%moci%")).thenReturn(List.of(moci));
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persist = mock(BiConsumer.class);

        AssistantChatResponse askUnit = assistantTransferService.handleTransferIntent("usr_01", "i1",
                new AssistantChatRequest("ses_c", "tf ke moci 200", null, null, null), "moci", null, persist);
        assertThat(askUnit.intentType()).isEqualTo(AssistantIntentTypeEnum.CLARIFICATION.name());
        assertThat(askUnit.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TRANSFER_AMOUNT_NEEDS_UNIT.format("200", "moci", "200", "200"));

        AssistantChatResponse askAmount = assistantTransferService.handleTransferIntent("usr_01", "i2",
                new AssistantChatRequest("ses_c", "tf ke moci", null, null, null), "moci", null, persist);
        assertThat(askAmount.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TRANSFER_ASK_AMOUNT_FOR_RECIPIENT.format("moci"));
        verify(persist, org.mockito.Mockito.times(2))
                .accept(AssistantIntentOutcomeEnum.TRANSFER_AWAITING_AMOUNT.name(), null);

        AssistantChatResponse askRecipient = assistantTransferService.handleTransferIntent("usr_01", "i3",
                new AssistantChatRequest("ses_c", "tf 200rb", null, null, null), null, 200_000L, persist);
        assertThat(askRecipient.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TRANSFER_ASK_RECIPIENT_FOR_AMOUNT.format("Rp200.000"));

        AssistantChatResponse askBoth = assistantTransferService.handleTransferIntent("usr_01", "i4",
                new AssistantChatRequest("ses_c", "tf dong", null, null, null), null, null, persist);
        assertThat(askBoth.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TRANSFER_ASK_RECIPIENT_AND_AMOUNT.getTemplate());
        // Both questions are remembered, so a bare name reply ("andi") continues the transfer.
        verify(persist, org.mockito.Mockito.times(2))
                .accept(AssistantIntentOutcomeEnum.TRANSFER_AWAITING_RECIPIENT.name(), null);
    }

    @Test
    void handleTransferIntent_returnsNotFoundWhenExactAndFuzzyEmpty() {
        when(recipientRepository.searchActiveRecipientsWithBank("usr_01", "%unknown%")).thenReturn(List.of());
        when(recipientSlotResolver.resolveAliasForUser("usr_01", "Transfer ke Unknown 100rb"))
                .thenReturn(Optional.empty());

        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persistIntentNow = mock(BiConsumer.class);
        AssistantChatResponse response = assistantTransferService.handleTransferIntent(
                "usr_01",
                "intent_nf",
                new AssistantChatRequest("ses_t1", "Transfer ke Unknown 100rb", null, null, null),
                "Unknown",
                100_000L,
                persistIntentNow
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.NOT_FOUND.name());
        assertThat(response.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TRANSFER_RECIPIENT_NOT_FOUND.format("Unknown"));
        // The amount is kept, so a reply of just the right name finishes the draft.
        verify(persistIntentNow).accept(AssistantIntentOutcomeEnum.TRANSFER_AWAITING_RECIPIENT.name(), null);
    }

    @Test
    void handleTransferIntent_withoutAmountAndUnknownName_letsAConfidentModelRejectIt() {
        when(recipientRepository.searchActiveRecipientsWithBank(eq("usr_01"), anyString())).thenReturn(List.of());
        when(recipientSlotResolver.resolveAliasForUser(eq("usr_01"), anyString())).thenReturn(Optional.empty());
        when(aiProviderRouter.onnxAnalysisForRouting("transfer angin")).thenReturn(Optional.of(modelSays("OUT_OF_SCOPE", 0.99)));
        when(aiProviderRouter.onnxAnalysisForRouting("transfer cakra")).thenReturn(Optional.of(modelSays("OUT_OF_SCOPE", 0.83)));
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persist = mock(BiConsumer.class);

        AssistantChatResponse rejected = assistantTransferService.handleTransferIntent("usr_01", "i_oos",
                new AssistantChatRequest("ses_n", "transfer angin", null, null, null), "angin", null, persist);
        assertThat(rejected.intentType()).isEqualTo(AssistantIntentTypeEnum.OUT_OF_SCOPE.name());
        assertThat(rejected.replyText()).isEqualTo(AssistantReplyMessageEnum.OUT_OF_SCOPE.getTemplate());
        verifyNoInteractions(persist);

        // Below the 0.90 trust bar "cakra" may well be a name: say no contact matched, do not ask for an amount.
        AssistantChatResponse unsure = assistantTransferService.handleTransferIntent("usr_01", "i_nf",
                new AssistantChatRequest("ses_n", "transfer cakra", null, null, null), "cakra", null, persist);
        assertThat(unsure.intentType()).isEqualTo(AssistantIntentTypeEnum.NOT_FOUND.name());
        assertThat(unsure.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TRANSFER_RECIPIENT_UNKNOWN_NO_AMOUNT.format("cakra"));
        verify(persist).accept(AssistantIntentOutcomeEnum.TRANSFER_AWAITING_RECIPIENT.name(), null);
    }

    @Test
    void handleTransferIntent_contactWinsOverModel_soAContactNamedCahayaStillTransfers() {
        RecipientWithBankProjection cahaya = mockRecipient("rcp_10", "Cahaya", "Cahaya Putri", "009", "BNI", "9988776655");
        when(recipientRepository.searchActiveRecipientsWithBank("usr_01", "%cahaya%")).thenReturn(List.of(cahaya));
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persist = mock(BiConsumer.class);

        AssistantChatResponse response = assistantTransferService.handleTransferIntent("usr_01", "i_c",
                new AssistantChatRequest("ses_n", "transfer cahaya", null, null, null), "cahaya", null, persist);

        assertThat(response.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TRANSFER_ASK_AMOUNT_FOR_RECIPIENT.format("cahaya"));
        verifyNoInteractions(aiProviderRouter);
    }

    private static OnnxLocalNluProvider.Analysis modelSays(String label, double p1) {
        return new OnnxLocalNluProvider.Analysis(
                new OnnxLocalNluProvider.InferenceDetail(label, "OUT_OF_SCOPE", p1, 1 - p1, 2 * p1 - 1, "OOS_CLASS_PREDICTED"),
                null);
    }

    @Test
    void handleTransferIntent_preparesDraftWithExtremeWarningFromMedianRepository() {
        RecipientWithBankProjection siti = mockRecipient("rcp_01", "Siti", "Siti Rahmawati", "009", "BNI", "1122334455");
        Account source = activeAccount("acc_01", 5_000_000L);
        TransferInquiryDataDto inquiry = new TransferInquiryDataDto("trf_inq_1", "2026-12-11T12:00:00+07:00", null, List.of(), List.of());

        when(recipientRepository.searchActiveRecipientsWithBank("usr_01", "%siti%")).thenReturn(List.of(siti));
        when(accountRepository.findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                "usr_01", AccountStatusEnum.ACTIVE.name()
        )).thenReturn(List.of(source));
        when(transfersService.isHomeBank("009")).thenReturn(true);
        when(transfersService.resolveMethodFee("INTERNAL")).thenReturn(BigDecimal.ZERO);
        when(accountLedgerEntryRepository.findMedianOutgoingTransferAmount(
                "usr_01", LedgerCategoryCodeEnum.OUTGOING_TRANSFER.name(), LedgerEntryTypeEnum.DEBIT.name()
        )).thenReturn(BigDecimal.valueOf(200_000L));
        when(transfersService.createTransferDraft(
                "usr_01", "intent_trf", "rcp_01", "acc_01", "009",
                "1122334455", "Siti Rahmawati", "INTERNAL", BigDecimal.valueOf(1_500_000L)
        )).thenReturn(inquiry);

        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persistIntentNow = mock(BiConsumer.class);

        AssistantChatResponse response = assistantTransferService.handleTransferIntent(
                "usr_01",
                "intent_trf",
                new AssistantChatRequest("ses_t2", "Transfer ke Siti 1,5jt", null, null, null),
                "Siti",
                1_500_000L,
                persistIntentNow
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.TRANSFER_INTENT.name());
        verify(persistIntentNow).accept(AssistantIntentTypeEnum.TRANSFER_INTENT.name(), null);

        AssistantTransferPayload payload = (AssistantTransferPayload) response.payload();
        assertThat(payload.isExtremeAmount()).isTrue();
        assertThat(payload.extremeWarningText()).contains("8x");
    }

    @Test
    void handleTransferIntent_returnsInsufficientBalanceWithAlternativeAccounts() {
        RecipientWithBankProjection budi = mockRecipient("rcp_02", "Budi", "Budi Santoso", "014", "BCA", "9988776655");
        Account lowPrimary = activeAccount("acc_01", 100_000L);
        Account richSecondary = activeAccount("acc_02", 2_000_000L);
        richSecondary.setIsPrimary(0);
        richSecondary.setProductName("TAPLUS BISNIS");

        when(recipientRepository.searchActiveRecipientsWithBank("usr_01", "%budi%")).thenReturn(List.of(budi));
        when(accountRepository.findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                "usr_01", AccountStatusEnum.ACTIVE.name()
        )).thenReturn(List.of(lowPrimary, richSecondary));
        when(transfersService.isHomeBank("014")).thenReturn(false);
        when(transfersService.resolveMethodFee("BI_FAST")).thenReturn(BigDecimal.valueOf(2_500L));

        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persistIntentNow = mock(BiConsumer.class);

        AssistantChatResponse response = assistantTransferService.handleTransferIntent(
                "usr_01",
                "intent_insuff",
                new AssistantChatRequest("ses_t3", "Transfer ke Budi 500rb", null, null, null),
                "Budi",
                500_000L,
                persistIntentNow
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.INSUFFICIENT_BALANCE.name());
        verifyNoInteractions(persistIntentNow);

        AssistantInsufficientBalancePayload payload = (AssistantInsufficientBalancePayload) response.payload();
        assertThat(payload.requiredAmount()).isEqualTo(502_500L);
        assertThat(payload.availableBalance()).isEqualTo(100_000L);
        assertThat(payload.alternativeSources()).hasSize(1);
        assertThat(payload.alternativeSources().getFirst().id()).isEqualTo("acc_02");
        assertThat(payload.pendingTarget().amount()).isEqualTo(500_000L);
    }

    @Test
    void handleTransferIntent_returnsFuzzySuggestionAndPersistsSuggestionOutcome() {
        RecipientWithBankProjection rina = mockRecipient("rcp_03", "Rina", "Rina Kartika", "009", "BNI", "5566778899");
        when(recipientRepository.searchActiveRecipientsWithBank("usr_01", "%riina%")).thenReturn(List.of());
        when(recipientSlotResolver.resolveAliasForUser("usr_01", "Transfer ke Riina 150rb"))
                .thenReturn(Optional.of("Rina"));
        when(recipientRepository.searchActiveRecipientsWithBank("usr_01", "%rina%")).thenReturn(List.of(rina));

        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persistIntentNow = mock(BiConsumer.class);

        AssistantChatResponse response = assistantTransferService.handleTransferIntent(
                "usr_01",
                "intent_fuzzy",
                new AssistantChatRequest("ses_t4", "Transfer ke Riina 150rb", null, null, null),
                "Riina",
                150_000L,
                persistIntentNow
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.DISAMBIGUATION.name());
        assertThat(response.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TRANSFER_SUGGEST_SINGLE_RECIPIENT.format("Riina", "Rina"));

        AssistantDisambiguationPayload payload = (AssistantDisambiguationPayload) response.payload();
        assertThat(payload.candidates()).hasSize(1);
        verify(persistIntentNow).accept(AssistantIntentOutcomeEnum.RECIPIENT_SUGGESTION.name(), payload);
    }

    @Test
    void handleTransferIntent_returnsDisambiguationWhenMultipleExactMatches() {
        RecipientWithBankProjection andiSatu = mockRecipient("rcp_04", "Andi", "Andi Pratama", "009", "BNI", "1111222233");
        RecipientWithBankProjection andiDua = mockRecipient("rcp_05", "Andi B", "Andi Budiman", "014", "BCA", "4444555566");
        when(recipientRepository.searchActiveRecipientsWithBank("usr_01", "%andi%"))
                .thenReturn(List.of(andiSatu, andiDua));

        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persistIntentNow = mock(BiConsumer.class);

        AssistantChatResponse response = assistantTransferService.handleTransferIntent(
                "usr_01",
                "intent_multi",
                new AssistantChatRequest("ses_t5", "Transfer ke Andi 300rb", null, null, null),
                "Andi",
                300_000L,
                persistIntentNow
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.DISAMBIGUATION.name());
        assertThat(response.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TRANSFER_DISAMBIGUATION_PROMPT.format("Andi"));
        AssistantDisambiguationPayload payload = (AssistantDisambiguationPayload) response.payload();
        assertThat(payload.candidates()).hasSize(2);
        verifyNoInteractions(persistIntentNow);
    }

    @Test
    void handleTransferFollowUp_updatesAmountAndRewritesRevisionReply() {
        RecipientWithBankProjection siti = mockRecipient("rcp_01", "Siti", "Siti Rahmawati", "009", "BNI", "1122334455");
        Account source = activeAccount("acc_01", 5_000_000L);
        TransferInquiryDataDto inquiry = new TransferInquiryDataDto("trf_inq_2", "2026-12-11T12:05:00+07:00", null, List.of(), List.of());

        when(recipientRepository.findRecipientWithBankByIdAndUserId("rcp_01", "usr_01"))
                .thenReturn(Optional.of(siti));
        when(accountRepository.findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                "usr_01", AccountStatusEnum.ACTIVE.name()
        )).thenReturn(List.of(source));
        when(transfersService.isHomeBank("009")).thenReturn(true);
        when(transfersService.resolveMethodFee("INTERNAL")).thenReturn(BigDecimal.ZERO);
        when(accountLedgerEntryRepository.findMedianOutgoingTransferAmount(
                "usr_01", LedgerCategoryCodeEnum.OUTGOING_TRANSFER.name(), LedgerEntryTypeEnum.DEBIT.name()
        )).thenReturn(BigDecimal.valueOf(500_000L));
        when(transfersService.createTransferDraft(
                "usr_01", "intent_fu", "rcp_01", "acc_01", "009",
                "1122334455", "Siti Rahmawati", "INTERNAL", BigDecimal.valueOf(250_000L)
        )).thenReturn(inquiry);

        var activeDraft = new ActiveDraft(
                "drf_01", "intent_prev", "rcp_01", "acc_01", 200_000L, "Siti Rahmawati"
        );
        var slots = new FollowUpSlots(250_000L, null, null);
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persistIntentNow = mock(BiConsumer.class);

        AssistantChatResponse response = assistantTransferService.handleTransferFollowUp(
                "usr_01",
                "intent_fu",
                new AssistantChatRequest("ses_t6", "ubah jadi 250rb", null, null, null),
                activeDraft,
                slots,
                persistIntentNow
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.TRANSFER_INTENT.name());
        assertThat(response.replyText()).contains("nominal jadi").contains("Siti Rahmawati");
        verify(persistIntentNow).accept(AssistantIntentTypeEnum.TRANSFER_INTENT.name(), null);

        AssistantTransferPayload payload = (AssistantTransferPayload) response.payload();
        assertThat(payload.amount()).isEqualTo(250_000L);
    }

    @Test
    void handleSpendingAnomaly_returnsPrivacyNoticeWhenDisabled() {
        when(privacyService.isAnomalyAllowed("usr_01")).thenReturn(false);

        AssistantChatResponse response = assistantAnalyticsService.handleSpendingAnomaly("usr_01", "intent_priv");

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.GENERAL_HELP.name());
        assertThat(response.replyText())
                .isEqualTo(AssistantReplyMessageEnum.ANALYTICS_ANOMALY_PRIVACY_DISABLED.getTemplate());
        verifyNoInteractions(accountLedgerEntryRepository, categoryMonthlyBaselineRepository);
    }

    @Test
    void handleSpendingAnomaly_detectsAnomalyAbove20PercentFromRepositoryProjection() {
        when(privacyService.isAnomalyAllowed("usr_01")).thenReturn(true);

        CategorySpendTotalProjection fnbSpend = mockSpend("FOOD_BEVERAGE", 1_000_000L);
        CategorySpendTotalProjection trnSpend = mockSpend("TRANSPORT", 380_000L);
        when(accountLedgerEntryRepository.findCategorySpendTotalsByPeriod(
                eq("usr_01"), anyString(), eq(LedgerEntryTypeEnum.DEBIT.name())
        )).thenReturn(List.of(fnbSpend, trnSpend));

        CategoryMonthlyBaseline fnbBase = CategoryMonthlyBaseline.builder()
                .id("base_fnb").userId("usr_01").categoryCode("FOOD_BEVERAGE")
                .baselineAvgAmount(BigDecimal.valueOf(750_000L)).build();
        CategoryMonthlyBaseline trnBase = CategoryMonthlyBaseline.builder()
                .id("base_trn").userId("usr_01").categoryCode("TRANSPORT")
                .baselineAvgAmount(BigDecimal.valueOf(380_000L)).build();
        when(categoryMonthlyBaselineRepository.findByUserId("usr_01")).thenReturn(List.of(fnbBase, trnBase));
        when(gamificationService.loadQuests("usr_01")).thenReturn(List.of());

        AssistantChatResponse response = assistantAnalyticsService.handleSpendingAnomaly("usr_01", "intent_anom");

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.SPENDING_ANOMALY.name());
        AssistantSpendingAnomalyPayload payload = (AssistantSpendingAnomalyPayload) response.payload();
        assertThat(payload.baselineLabel())
                .isEqualTo(AssistantReplyMessageEnum.ANALYTICS_BASELINE_LABEL.getTemplate());
        assertThat(payload.anomalies()).hasSize(1);
        assertThat(payload.anomalies().getFirst().categoryCode()).isEqualTo("FOOD_BEVERAGE");
        assertThat(payload.anomalies().getFirst().increasePercentage()).isEqualTo(33.3);
    }

    @Test
    void handleSpendingAnomaly_usesLedgerHistoryForUsersWithoutStoredBaseline() {
        when(privacyService.isAnomalyAllowed("usr_02")).thenReturn(true);
        List<CategorySpendTotalProjection> thisMonth =
                List.of(mockSpend("FOOD_BEVERAGE", 600_000L), mockSpend("TRANSPORT", 110_000L));
        List<CategorySpendTotalProjection> usualMonth =
                List.of(mockSpend("FOOD_BEVERAGE", 400_000L), mockSpend("TRANSPORT", 100_000L));
        when(accountLedgerEntryRepository.findCategorySpendTotalsByPeriod(
                eq("usr_02"), anyString(), eq(LedgerEntryTypeEnum.DEBIT.name())
        )).thenReturn(thisMonth);
        YearMonth now = YearMonth.parse(WibTimeUtil.currentPeriodYm());
        when(accountLedgerEntryRepository.findCategoryMonthlyAverageBetween(
                "usr_02", now.minusMonths(4).toString(), now.minusMonths(1).toString(), LedgerEntryTypeEnum.DEBIT.name()
        )).thenReturn(usualMonth);
        // Stored row exists but the live ledger average wins for that category
        when(categoryMonthlyBaselineRepository.findByUserId("usr_02")).thenReturn(List.of(
                CategoryMonthlyBaseline.builder().id("b").userId("usr_02").categoryCode("FOOD_BEVERAGE")
                        .baselineAvgAmount(BigDecimal.valueOf(9_000_000L)).build()));
        when(gamificationService.loadQuests("usr_02")).thenReturn(List.of());

        AssistantSpendingAnomalyPayload payload = (AssistantSpendingAnomalyPayload)
                assistantAnalyticsService.handleSpendingAnomaly("usr_02", "intent_anom2").payload();

        // FOOD +50% is flagged, TRANSPORT +10% is below the 20% threshold
        assertThat(payload.anomalies()).hasSize(1);
        assertThat(payload.anomalies().getFirst().categoryCode()).isEqualTo("FOOD_BEVERAGE");
        assertThat(payload.anomalies().getFirst().increasePercentage()).isEqualTo(50.0);
    }

    @Test
    void handleMutationQuery_queriesPeriodAggregateAndMapsTopTransactions() {
        ParsedMutationCriteria criteria = new ParsedMutationCriteria(
                "2026-12", "Desember 2026", "FOOD_BEVERAGE", "Makanan & Minuman", null, false
        );
        MutationAggregateProjection aggregate = mockMutationAggregate(250_000L, 2L);
        MutationTransactionProjection tx = mockMutationTransaction(
                101L,
                "acc_01",
                "2026-12",
                OffsetDateTime.of(2026, 12, 10, 10, 30, 0, 0, ZoneOffset.ofHours(7)),
                "DEBIT",
                "FOOD_BEVERAGE",
                null,
                null,
                "QRIS",
                "SUCCESS",
                150_000L
        );

        when(accountLedgerEntryRepository.findMutationAggregate(
                eq("usr_01"),
                eq(LedgerEntryTypeEnum.DEBIT.name()),
                eq(LedgerEntryStatusEnum.FAILED.name()),
                eq(0),
                eq("2026-12"),
                any(OffsetDateTime.class),
                eq(0),
                any(OffsetDateTime.class),
                eq(1),
                eq("FOOD_BEVERAGE"),
                eq(0),
                eq("")
        )).thenReturn(aggregate);
        when(accountLedgerEntryRepository.findTop5MutationTransactions(
                eq("usr_01"),
                eq(LedgerEntryTypeEnum.DEBIT.name()),
                eq(0),
                eq("2026-12"),
                any(OffsetDateTime.class),
                eq(0),
                any(OffsetDateTime.class),
                eq(1),
                eq("FOOD_BEVERAGE"),
                eq(0),
                eq("")
        )).thenReturn(List.of(tx));

        AssistantChatResponse response = assistantAnalyticsService.handleMutationQuery(
                "usr_01", "intent_mut_1", criteria
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.MUTATION_QUERY.name());
        assertThat(response.replyText()).contains("Makanan & Minuman").contains(" pada Desember 2026")
                .contains("(2 transaksi)");

        AssistantMutationQueryPayload payload = (AssistantMutationQueryPayload) response.payload();
        assertThat(payload.totalAmount()).isEqualTo(250_000L);
        assertThat(payload.transactionCount()).isEqualTo(2);
        assertThat(payload.topTransactions()).hasSize(1);

        CategoryTransactionItemDto mapped = payload.topTransactions().getFirst();
        assertThat(mapped.id()).isEqualTo(AssistantIdPrefixEnum.LEDGER_TX.getPrefix() + "101");
        assertThat(mapped.title())
                .isEqualTo(AssistantReplyMessageEnum.ANALYTICS_FALLBACK_TRANSACTION_TITLE.getTemplate());
        assertThat(mapped.subtitle())
                .isEqualTo(AssistantReplyMessageEnum.ANALYTICS_FALLBACK_MERCHANT_SUBTITLE.getTemplate());
        assertThat(mapped.amount()).isEqualTo(150_000L);
    }

    @Test
    void handleMutationQuery_queriesDateRangeAndKeywordWhenEmpty() {
        OffsetDateTime start = OffsetDateTime.of(2026, 12, 5, 0, 0, 0, 0, ZoneOffset.ofHours(7));
        ParsedMutationCriteria criteria = new ParsedMutationCriteria(
                "2026-12", "7 hari terakhir", null, "Kopi", "kopi", false, start, null
        );
        MutationAggregateProjection emptyAggregate = mockMutationAggregate(0L, 0L);

        when(accountLedgerEntryRepository.findMutationAggregate(
                eq("usr_01"),
                eq(LedgerEntryTypeEnum.DEBIT.name()),
                eq(LedgerEntryStatusEnum.FAILED.name()),
                eq(1),
                eq("2026-12"),
                eq(start),
                eq(0),
                any(OffsetDateTime.class),
                eq(0),
                eq(""),
                eq(1),
                eq("%KOPI%")
        )).thenReturn(emptyAggregate);
        when(accountLedgerEntryRepository.findTop5MutationTransactions(
                eq("usr_01"),
                eq(LedgerEntryTypeEnum.DEBIT.name()),
                eq(1),
                eq("2026-12"),
                eq(start),
                eq(0),
                any(OffsetDateTime.class),
                eq(0),
                eq(""),
                eq(1),
                eq("%KOPI%")
        )).thenReturn(List.of());

        AssistantChatResponse response = assistantAnalyticsService.handleMutationQuery(
                "usr_01", "intent_mut_2", criteria
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.MUTATION_QUERY.name());
        assertThat(response.replyText()).isEqualTo(
                AssistantReplyMessageEnum.ANALYTICS_MUTATION_EMPTY.format("Kopi", " dalam 7 hari terakhir")
        );
        AssistantMutationQueryPayload payload = (AssistantMutationQueryPayload) response.payload();
        assertThat(payload.totalAmount()).isZero();
        assertThat(payload.transactionCount()).isZero();
        assertThat(payload.topTransactions()).isEmpty();
    }

    @Test
    void handleQuestProgress_countsUnlockedBadgesAndAvailableVouchers() {
        AssistantRpgProfileDto profile = new AssistantRpgProfileDto(
                3, 420, 600, 5, List.of(),
                new FinancialClassDto("THE_SAVER", "The Saver", "Hemat")
        );
        List<QuestItemDto> quests = List.of(
                new QuestItemDto("q1", "FOOD_BEVERAGE", "Hemat Kopi", "Limit kopi",
                        300_000L, 120_000L, 10, "Coffee Saver", "Voucher 15rb", 15_000L,
                        "ACTIVE", "SPEND_CAP", null, 0, false)
        );
        List<BadgeItemDto> badges = List.of(
                new BadgeItemDto("b1", "Badge 1", "Desc", "icon", "BRONZE", "SPEND", 1, 1, true, "10 Des"),
                new BadgeItemDto("b2", "Badge 2", "Desc", "icon", "SILVER", "SPEND", 0, 1, false, null)
        );
        List<VoucherItemDto> vouchers = List.of(
                new VoucherItemDto("v1", "Voucher A", "BNI", 10_000L, "Berlaku",
                        AssistantGamificationStatusEnum.VOUCHER_AVAILABLE.getValue()),
                new VoucherItemDto("v2", "Voucher B", "BNI", 10_000L, "Dipakai", "USED")
        );
        when(gamificationService.getRewardsWallet("usr_01"))
                .thenReturn(new RewardsWalletDataDto(profile, quests, badges, vouchers));

        AssistantChatResponse response = assistantAnalyticsService.handleQuestProgress("usr_01", "intent_quest");

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.QUEST_PROGRESS.name());
        assertThat(response.replyText()).isEqualTo(
                AssistantReplyMessageEnum.ANALYTICS_QUEST_PROGRESS_SUMMARY.format(3, 420, 1, 1)
        );
        AssistantQuestProgressPayload payload = (AssistantQuestProgressPayload) response.payload();
        assertThat(payload.unlockedBadgeCount()).isEqualTo(1);
        assertThat(payload.availableVoucherCount()).isEqualTo(1);
        assertThat(payload.quests()).hasSize(1);
    }

    private RecipientWithBankProjection mockRecipient(
            String id, String alias, String holder, String bankCode, String bankName, String accountNumber
    ) {
        RecipientWithBankProjection projection = mock(RecipientWithBankProjection.class);
        lenient().when(projection.getId()).thenReturn(id);
        lenient().when(projection.getAliasName()).thenReturn(alias);
        lenient().when(projection.getAccountHolderName()).thenReturn(holder);
        lenient().when(projection.getBankCode()).thenReturn(bankCode);
        lenient().when(projection.getBankName()).thenReturn(bankName);
        lenient().when(projection.getAccountNumber()).thenReturn(accountNumber);
        return projection;
    }

    private Account activeAccount(String id, long balance) {
        Account account = new Account();
        account.setId(id);
        account.setUserId("usr_01");
        account.setAccountNumber("1000000001");
        account.setProductName("TAPLUS BNI");
        account.setStatus(AccountStatusEnum.ACTIVE.name());
        account.setIsPrimary(1);
        account.setEffectiveBalance(BigDecimal.valueOf(balance));
        return account;
    }

    private CategorySpendTotalProjection mockSpend(String categoryCode, long amount) {
        CategorySpendTotalProjection projection = mock(CategorySpendTotalProjection.class);
        when(projection.getCategoryCode()).thenReturn(categoryCode);
        when(projection.getCurrentAmount()).thenReturn(BigDecimal.valueOf(amount));
        return projection;
    }

    private MutationAggregateProjection mockMutationAggregate(long totalAmount, long transactionCount) {
        MutationAggregateProjection projection = mock(MutationAggregateProjection.class);
        when(projection.getTotalAmount()).thenReturn(BigDecimal.valueOf(totalAmount));
        when(projection.getTransactionCount()).thenReturn(transactionCount);
        return projection;
    }

    private MutationTransactionProjection mockMutationTransaction(
            long ledgerEntryId,
            String accountId,
            String periodYm,
            OffsetDateTime createdAt,
            String entryType,
            String categoryCode,
            String merchantName,
            String description,
            String methodCode,
            String status,
            long amount
    ) {
        MutationTransactionProjection projection = mock(MutationTransactionProjection.class);
        when(projection.getLedgerEntryId()).thenReturn(ledgerEntryId);
        when(projection.getAccountId()).thenReturn(accountId);
        when(projection.getPeriodYm()).thenReturn(periodYm);
        when(projection.getCreatedAtUtc()).thenReturn(createdAt.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime());
        when(projection.getEntryType()).thenReturn(entryType);
        when(projection.getCategoryCode()).thenReturn(categoryCode);
        when(projection.getMerchantName()).thenReturn(merchantName);
        when(projection.getDescription()).thenReturn(description);
        when(projection.getMethodCode()).thenReturn(methodCode);
        when(projection.getStatus()).thenReturn(status);
        when(projection.getAmount()).thenReturn(BigDecimal.valueOf(amount));
        return projection;
    }

    @Test
    void handleMutationQuery_exactAmountNamesTheTransactionOrSaysItIsNotThere() {
        OffsetDateTime start = OffsetDateTime.of(2026, 9, 25, 0, 0, 0, 0, ZoneOffset.ofHours(7));
        ParsedMutationCriteria criteria = new ParsedMutationCriteria(
                "2026-12", "3 bulan terakhir", null, "Uang keluar", null, false, start, null, 45_000L);
        MutationTransactionProjection tx = mock(MutationTransactionProjection.class);
        when(tx.getMerchantName()).thenReturn("APOTEK SEHAT");
        when(tx.getAmount()).thenReturn(BigDecimal.valueOf(45_000L));
        when(accountLedgerEntryRepository.findLatestTransactionsByAmount(
                "usr_01", LedgerEntryTypeEnum.DEBIT.name(), BigDecimal.valueOf(45_000L), start))
                .thenReturn(List.of(tx)).thenReturn(List.of());

        assertThat(assistantAnalyticsService.handleMutationQuery("usr_01", "i1", criteria).replyText())
                .contains("Rp45.000", "APOTEK SEHAT", "1500046");
        assertThat(assistantAnalyticsService.handleMutationQuery("usr_01", "i2", criteria).replyText())
                .contains("tidak menemukan", "Rp45.000");
    }

    @Test
    void describeFees_readsTheTransferMethodMaster() {
        var free = id.bni.nara.module.transfers.model.entity.TransferMethod.builder()
                .methodCode("INTERNAL").methodName("Transfer Sesama BNI (Gratis)").feeAmount(BigDecimal.ZERO).build();
        var fast = id.bni.nara.module.transfers.model.entity.TransferMethod.builder()
                .methodCode("BI_FAST").methodName("Transfer BI Fast (Rp2.500)").feeAmount(BigDecimal.valueOf(3_000L)).build();
        when(transfersService.findActiveMethods()).thenReturn(List.of(free, fast));

        assertThat(assistantTransferService.describeFees().orElseThrow().replyText())
                .contains("Transfer Sesama BNI gratis", "Transfer BI Fast Rp3.000").doesNotContain("Rp2.500");
    }
}
