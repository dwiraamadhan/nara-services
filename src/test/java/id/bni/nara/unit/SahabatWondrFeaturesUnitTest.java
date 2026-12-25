package id.bni.nara.unit;

import id.bni.nara.common.config.FeeProperties;
import id.bni.nara.module.accounts.mapper.AccountMapper;
import id.bni.nara.module.accounts.model.constants.AccountStatusEnum;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.model.entity.EwalletAccount;
import id.bni.nara.module.accounts.model.entity.EwalletProvider;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.accounts.repository.EwalletAccountRepository;
import id.bni.nara.module.accounts.repository.EwalletProviderRepository;
import id.bni.nara.module.assistant.ai.AiProviderRouter;
import id.bni.nara.module.assistant.mapper.AssistantMapper;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.dto.request.AssistantChatRequest;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.parser.ConversationEdgeCases;
import id.bni.nara.module.assistant.parser.RecipientSlotResolver;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedMutationCriteria;
import id.bni.nara.module.assistant.repository.CategoryMonthlyBaselineRepository;
import id.bni.nara.module.assistant.repository.EwalletTopupDraftRepository;
import id.bni.nara.module.assistant.repository.EwalletTopupRepository;
import id.bni.nara.module.assistant.service.AssistantAnalyticsService;
import id.bni.nara.module.assistant.service.AssistantEwalletTopupDraftService;
import id.bni.nara.module.assistant.service.AssistantIntentResolver;
import id.bni.nara.module.assistant.service.AssistantTransferService;
import id.bni.nara.module.assistant.service.TransferFollowUpService;
import id.bni.nara.module.assistant.service.WondrFaqService;
import id.bni.nara.module.assistant.support.AssistantEdgeCaseHandler;
import id.bni.nara.module.assistant.support.AssistantFinancialCalculator;
import id.bni.nara.module.assistant.parser.TransferFollowUpParser;
import id.bni.nara.module.assistant.validator.EwalletTopupPolicyValidator;
import id.bni.nara.module.assistant.validator.TransferAmountRiskEvaluator;
import id.bni.nara.module.gamification.model.dto.response.AssistantRpgProfileDto;
import id.bni.nara.module.gamification.model.dto.response.BadgeItemDto;
import id.bni.nara.module.gamification.model.dto.response.FinancialClassDto;
import id.bni.nara.module.gamification.model.dto.response.QuestItemDto;
import id.bni.nara.module.gamification.model.dto.response.RewardsWalletDataDto;
import id.bni.nara.module.gamification.service.GamificationService;
import id.bni.nara.module.privacy.service.PrivacyService;
import id.bni.nara.module.transactions.model.constants.LedgerEntryTypeEnum;
import id.bni.nara.module.transactions.repository.AccountLedgerEntryRepository;
import id.bni.nara.module.transactions.repository.projection.CategorySpendTotalProjection;
import id.bni.nara.module.transactions.repository.projection.MutationAggregateProjection;
import id.bni.nara.module.transactions.repository.projection.MutationTransactionProjection;
import id.bni.nara.module.transfers.model.dto.response.TransferInquiryDataDto;
import id.bni.nara.module.transfers.repository.RecipientRepository;
import id.bni.nara.module.transfers.repository.TransferRepository;
import id.bni.nara.module.transfers.repository.projection.RecipientWithBankProjection;
import id.bni.nara.module.transfers.service.TransfersService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SahabatWondrFeaturesUnitTest {

    @Mock private RecipientRepository recipientRepository;
    @Mock private AccountRepository accountRepository;
    @Mock private RecipientSlotResolver recipientSlotResolver;
    @Mock private TransfersService transfersService;
    @Mock private AiProviderRouter aiProviderRouter;
    @Mock private TransferRepository transferRepository;
    @Mock private EwalletAccountRepository ewalletAccountRepository;
    @Mock private EwalletProviderRepository ewalletProviderRepository;
    @Mock private EwalletTopupDraftRepository ewalletTopupDraftRepository;
    @Mock private EwalletTopupRepository ewalletTopupRepository;
    @Mock private AccountLedgerEntryRepository accountLedgerEntryRepository;
    @Mock private CategoryMonthlyBaselineRepository categoryMonthlyBaselineRepository;
    @Mock private PrivacyService privacyService;
    @Mock private GamificationService gamificationService;

    private final Tier0IndonesianParser parser = new Tier0IndonesianParser();
    private final AssistantMapper assistantMapper = new AssistantMapper(new AccountMapper());

    @Test
    void conversationalRepairCatchesConfusedUserReactions() {
        ConversationEdgeCases edgeCases = new ConversationEdgeCases(parser);
        assertThat(edgeCases.classify("kok gituu")).isEqualTo(ConversationEdgeCases.Kind.CONVERSATIONAL_REPAIR);
        assertThat(edgeCases.classify("kenapa kok ngaco")).isEqualTo(ConversationEdgeCases.Kind.CONVERSATIONAL_REPAIR);
        assertThat(edgeCases.classify("gak nyambung deh")).isEqualTo(ConversationEdgeCases.Kind.CONVERSATIONAL_REPAIR);
        assertThat(edgeCases.classify("iyaaa coba gimana")).isEqualTo(ConversationEdgeCases.Kind.CONVERSATIONAL_REPAIR);
        assertThat(edgeCases.classify("bukan itu maksudnya")).isEqualTo(ConversationEdgeCases.Kind.CONVERSATIONAL_REPAIR);
        assertThat(edgeCases.classify("gak paham")).isEqualTo(ConversationEdgeCases.Kind.CONVERSATIONAL_REPAIR);
        assertThat(edgeCases.classify("transfer ke siti 50rb")).isEqualTo(ConversationEdgeCases.Kind.NONE);
    }

    @Test
    void tier0NormalizesElongatedLettersAndChatShorthandWithoutTouchingNames() {
        assertThat(parser.normalizeTypos("transferrrr ke sitiii 50rb")).isEqualTo("transfer ke sitiii 50rb");
        assertThat(parser.normalizeTypos("brp pengeluaran bln ini bgt")).isEqualTo("berapa pengeluaran bulan ini banget");
        assertThat(parser.parse("boroossss banget gak sih bln ini").action())
                .isEqualTo(Tier0IndonesianParser.ParsedAction.SPENDING_ANOMALY);
        assertThat(parser.parse("transferrrr ke siti 50rb").action())
                .isEqualTo(Tier0IndonesianParser.ParsedAction.TRANSFER);
    }

    @Test
    void repeatTransferPreparesDraftFromLastSuccessfulAmountAndStillRequiresConfirmation() {
        assertThat(Tier0IndonesianParser.isRepeatIntent("ulangi transfer terakhir ke siti")).isTrue();
        assertThat(parser.extractRecipientQuery("ulangi transfer terakhir ke siti")).isEqualToIgnoringCase("siti");

        TransferAmountRiskEvaluator riskEvaluator = new TransferAmountRiskEvaluator(accountLedgerEntryRepository);
        AssistantTransferService transferService = new AssistantTransferService(
                recipientRepository, accountRepository, recipientSlotResolver, transfersService,
                riskEvaluator, assistantMapper, aiProviderRouter, transferRepository
        );

        RecipientWithBankProjection siti = mock(RecipientWithBankProjection.class);
        lenient().when(siti.getId()).thenReturn("rec_siti");
        lenient().when(siti.getAliasName()).thenReturn("Siti");
        lenient().when(siti.getAccountHolderName()).thenReturn("Siti Aminah");
        lenient().when(siti.getAccountNumber()).thenReturn("1122334455");
        lenient().when(siti.getBankCode()).thenReturn("009");
        lenient().when(siti.getBankName()).thenReturn("BNI");

        when(recipientRepository.searchActiveRecipientsWithBank("usr_01", "%siti%")).thenReturn(List.of(siti));
        when(transferRepository.findRecentSuccessfulTransferAmountsToRecipient(
                eq("usr_01"), eq("SUCCESS"), eq("rec_siti"), eq("Siti Aminah"), any(Pageable.class)))
                .thenReturn(List.of(BigDecimal.valueOf(75_000)));

        Account source = activeAccount("acc_01", 1_000_000L);
        when(accountRepository.findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc("usr_01", AccountStatusEnum.ACTIVE.name()))
                .thenReturn(List.of(source));
        when(transfersService.isHomeBank("009")).thenReturn(true);
        when(transfersService.resolveMethodFee("INTERNAL")).thenReturn(BigDecimal.ZERO);
        when(transfersService.createTransferDraft(
                "usr_01", "int_01", "rec_siti", "acc_01", "009",
                "1122334455", "Siti Aminah", "INTERNAL", BigDecimal.valueOf(75_000L)))
                .thenReturn(new TransferInquiryDataDto("tok_repeat_1", "2026-12-24T12:45:00+07:00", null, List.of(), List.of()));

        AssistantChatRequest req = new AssistantChatRequest("ses_1", "ulangi transfer terakhir ke siti", null, null, null);
        AssistantChatResponse resp = transferService.handleTransferIntent("usr_01", "int_01", req, "siti", null, (o, p) -> {});

        assertThat(resp.intentType()).isEqualTo(AssistantIntentTypeEnum.TRANSFER_INTENT.name());
        assertThat(resp.replyText()).contains("Rp75.000").contains("Siti Aminah").contains("konfirmasi & PIN");
        verify(transfersService).createTransferDraft(
                "usr_01", "int_01", "rec_siti", "acc_01", "009",
                "1122334455", "Siti Aminah", "INTERNAL", BigDecimal.valueOf(75_000L));
    }

    @Test
    void repeatTopupPreparesDraftFromLastSuccessfulWalletAmount() {
        EwalletTopupPolicyValidator policyValidator = new EwalletTopupPolicyValidator(new FeeProperties(1500L));
        AssistantEwalletTopupDraftService topupService = new AssistantEwalletTopupDraftService(
                ewalletAccountRepository, ewalletProviderRepository, ewalletTopupDraftRepository,
                accountRepository, assistantMapper, policyValidator, ewalletTopupRepository
        );

        EwalletProvider gopay = new EwalletProvider();
        gopay.setProviderCode("GOPAY");
        gopay.setProviderName("GoPay");
        gopay.setAdminFee(BigDecimal.valueOf(1500));
        gopay.setMinTopupAmount(BigDecimal.valueOf(10_000));
        gopay.setMaxTopupAmount(BigDecimal.valueOf(2_000_000));
        gopay.setIsActive(1);
        when(ewalletProviderRepository.findById("GOPAY")).thenReturn(Optional.of(gopay));

        EwalletAccount wallet = new EwalletAccount();
        wallet.setId("ew_01");
        wallet.setUserId("usr_01");
        wallet.setProviderCode("GOPAY");
        wallet.setProviderName("GoPay");
        wallet.setPhoneNumber("081234567890");
        wallet.setIsLinked(1);
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr_01", "GOPAY"))
                .thenReturn(List.of(wallet));
        when(ewalletTopupRepository.findRecentSuccessfulTopupAmountsByWallet(
                eq("usr_01"), eq("ew_01"), eq("SUCCESS"), any(Pageable.class)))
                .thenReturn(List.of(BigDecimal.valueOf(50_000)));

        Account source = activeAccount("acc_01", 1_000_000L);
        when(accountRepository.findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc("usr_01", AccountStatusEnum.ACTIVE.name()))
                .thenReturn(List.of(source));

        AssistantChatRequest req = new AssistantChatRequest("ses_1", "isi gopay sama kayak terakhir", null, null, null);
        AssistantChatResponse resp = topupService.handleTopupEwalletIntent("usr_01", "int_02", req, "GOPAY", null, null, (o, p) -> {});

        assertThat(resp.intentType()).isEqualTo(AssistantIntentTypeEnum.TOPUP_BILL_INTENT.name());
        assertThat(resp.replyText()).contains("GoPay").contains("Rp50.000").contains("konfirmasi & PIN");
    }

    @Test
    void lastTimeQuestionNamesTheNewestTransaction() {
        AssistantAnalyticsService analytics = new AssistantAnalyticsService(
                accountLedgerEntryRepository, categoryMonthlyBaselineRepository,
                privacyService, gamificationService, assistantMapper
        );
        MutationAggregateProjection agg = mock(MutationAggregateProjection.class);
        when(agg.getTotalAmount()).thenReturn(BigDecimal.valueOf(2_500_000));
        when(agg.getTransactionCount()).thenReturn(2L);
        when(accountLedgerEntryRepository.findMutationAggregate(
                anyString(), eq("DEBIT"), anyString(), eq(1), any(), any(), anyInt(), any(), anyInt(), any(), eq(1), eq("% SITI%")))
                .thenReturn(agg);
        MutationTransactionProjection newest = mock(MutationTransactionProjection.class);
        when(newest.getMerchantName()).thenReturn("BNI · SITI RAHMAWATI");
        when(newest.getEntryType()).thenReturn("DEBIT");
        when(newest.getCategoryCode()).thenReturn("OUTGOING_TRANSFER");
        when(newest.getAmount()).thenReturn(BigDecimal.valueOf(500_000));
        when(newest.getCreatedAtUtc()).thenReturn(java.time.LocalDateTime.of(2026, 11, 25, 7, 20));
        when(accountLedgerEntryRepository.findTop5MutationTransactions(
                anyString(), anyString(), anyInt(), any(), any(), anyInt(), any(), anyInt(), any(), anyInt(), any()))
                .thenReturn(List.of(newest));

        String question = "kapan terakhir aku transfer ke siti";
        assertThat(AssistantAnalyticsService.needsExtraMutationInsight(question)).isTrue();
        String reply = analytics.handleMutationQuery("usr_01", "int_05",
                new Tier0IndonesianParser().parse(question).mutationCriteria(), question).replyText();

        assertThat(reply).contains("Uang keluar ke Siti dalam 12 bulan terakhir")
                .contains("Yang terakhir 25 Nov 2026, BNI · SITI RAHMAWATI, sebesar Rp500.000.");
    }

    @Test
    void mutationQueryAppendsComparisonAndTopCategoriesWhenAsked() {
        AssistantAnalyticsService analytics = new AssistantAnalyticsService(
                accountLedgerEntryRepository, categoryMonthlyBaselineRepository,
                privacyService, gamificationService, assistantMapper
        );
        MutationAggregateProjection curAgg = mock(MutationAggregateProjection.class);
        when(curAgg.getTotalAmount()).thenReturn(BigDecimal.valueOf(600_000));
        when(curAgg.getTransactionCount()).thenReturn(6L);

        MutationAggregateProjection prevAgg = mock(MutationAggregateProjection.class);
        when(prevAgg.getTotalAmount()).thenReturn(BigDecimal.valueOf(500_000));

        when(accountLedgerEntryRepository.findMutationAggregate(
                eq("usr_01"), eq(LedgerEntryTypeEnum.DEBIT.name()), anyString(),
                eq(0), eq("2026-12"), any(), anyInt(), any(), anyInt(), any(), anyInt(), any()))
                .thenReturn(curAgg);
        when(accountLedgerEntryRepository.findMutationAggregate(
                eq("usr_01"), eq(LedgerEntryTypeEnum.DEBIT.name()), anyString(),
                eq(0), eq("2026-11"), any(), anyInt(), any(), anyInt(), any(), anyInt(), any()))
                .thenReturn(prevAgg);
        when(accountLedgerEntryRepository.findTop5MutationTransactions(
                anyString(), anyString(), anyInt(), any(), any(), anyInt(), any(), anyInt(), any(), anyInt(), any()))
                .thenReturn(List.of());

        CategorySpendTotalProjection food = mock(CategorySpendTotalProjection.class);
        when(food.getCategoryCode()).thenReturn("FOOD");
        when(food.getCurrentAmount()).thenReturn(BigDecimal.valueOf(400_000));
        when(accountLedgerEntryRepository.findCategorySpendTotalsByPeriod("usr_01", "2026-12", "DEBIT"))
                .thenReturn(List.of(food));

        ParsedMutationCriteria criteria = new ParsedMutationCriteria("2026-12", "Desember 2026", null, "Semua Pengeluaran", null, false);
        AssistantChatResponse resp = analytics.handleMutationQuery(
                "usr_01", "int_03", criteria, "pengeluaran terbesar bulan ini dibanding bulan lalu gimana?"
        );

        assertThat(resp.replyText()).contains("Rp600.000").contains("naik Rp100.000 (+20.0%)").contains("Pos pengeluaran terbesar:");
    }

    @Test
    void questProgressIncludesRemainingXpAndClosestQuestCoachingWhenAsked() {
        AssistantAnalyticsService analytics = new AssistantAnalyticsService(
                accountLedgerEntryRepository, categoryMonthlyBaselineRepository,
                privacyService, gamificationService, assistantMapper
        );
        AssistantRpgProfileDto profile = new AssistantRpgProfileDto(
                2, 180, 250, 4, List.of(), new FinancialClassDto("SAVER", "Penabung", "desc")
        );
        QuestItemDto q1 = new QuestItemDto(
                "q1", "FOOD", "Hemat Kopi", "desc", 300_000, 100_000, 5,
                "Badge", "Voucher", 10_000, "ACTIVE", "ACTION_COUNT", 4, 3, false
        );
        BadgeItemDto b1 = new BadgeItemDto("b1", "B1", "d", "icon", "BRONZE", "SPEND", 1, 1, true, "10 Des");
        when(gamificationService.getRewardsWallet("usr_01")).thenReturn(
                new RewardsWalletDataDto(profile, List.of(q1), List.of(b1), List.of())
        );

        AssistantChatResponse resp = analytics.handleQuestProgress(
                "usr_01", "int_04", "quest mana yang paling dekat selesai dan kurang berapa xp lagi?"
        );
        assertThat(resp.replyText())
                .contains("Level 2 (180 Healthy XP)")
                .contains("Tinggal 70 XP lagi untuk naik ke Level 3")
                .contains("Quest paling dekat selesai: \"Hemat Kopi\"");
    }

    @Test
    void multiTurnMutationFollowUpInheritsPreviousCategoryOrPeriod() {
        TransferFollowUpService followUpService = mock(TransferFollowUpService.class);
        AssistantTransferService transferService = mock(AssistantTransferService.class);
        AssistantEwalletTopupDraftService topupDraftService = mock(AssistantEwalletTopupDraftService.class);
        ConversationEdgeCases edgeCases = new ConversationEdgeCases(parser);
        AssistantEdgeCaseHandler edgeHandler = new AssistantEdgeCaseHandler(edgeCases, followUpService, parser);
        AssistantIntentResolver resolver = new AssistantIntentResolver(
                parser, recipientSlotResolver, aiProviderRouter, followUpService,
                new TransferFollowUpParser(parser), transferService, edgeHandler,
                topupDraftService, new WondrFaqService(), new AssistantFinancialCalculator(parser)
        );

        when(followUpService.findRecentMutationMessage("usr_01", "ses_mt"))
                .thenReturn(Optional.of("pengeluaran makan bulan ini berapa?"));

        var resolvedPeriodSwitch = resolver.resolve(
                "usr_01", new AssistantChatRequest("ses_mt", "kalau bulan lalu?", null, null, null)
        );
        assertThat(resolvedPeriodSwitch.resolvedAction()).isEqualTo(Tier0IndonesianParser.ParsedAction.MUTATION_QUERY);
        assertThat(resolvedPeriodSwitch.mutationCriteria()).isNotNull();
        assertThat(resolvedPeriodSwitch.mutationCriteria().categoryCode()).isEqualTo("FOOD_BEVERAGE");
        assertThat(resolvedPeriodSwitch.mutationCriteria().periodLabel()).isNotEqualTo(
                parser.parseMutationCriteria("pengeluaran makan bulan ini berapa?").periodLabel()
        );

        when(followUpService.findRecentMutationMessage("usr_01", "ses_mt"))
                .thenReturn(Optional.of("mutasi bulan oktober"));
        var resolvedKeywordSwitch = resolver.resolve(
                "usr_01", new AssistantChatRequest("ses_mt", "yang kopi aja?", null, null, null)
        );
        assertThat(resolvedKeywordSwitch.resolvedAction()).isEqualTo(Tier0IndonesianParser.ParsedAction.MUTATION_QUERY);
        assertThat(resolvedKeywordSwitch.mutationCriteria()).isNotNull();
        assertThat(resolvedKeywordSwitch.mutationCriteria().keywordFilter()).isEqualTo("KOPI");
        assertThat(resolvedKeywordSwitch.mutationCriteria().periodLabel()).containsIgnoringCase("Oktober");
    }

    private static Account activeAccount(String id, long balance) {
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
}
