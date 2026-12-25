package id.bni.nara.unit;

import id.bni.nara.common.config.FeeProperties;
import id.bni.nara.common.constants.ErrorCodeEnum;
import id.bni.nara.common.exception.error.BusinessException;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.accounts.mapper.AccountMapper;
import id.bni.nara.module.accounts.model.constants.AccountStatusEnum;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.model.entity.EwalletAccount;
import id.bni.nara.module.accounts.model.entity.EwalletProvider;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.accounts.repository.EwalletAccountRepository;
import id.bni.nara.module.accounts.repository.EwalletProviderRepository;
import id.bni.nara.module.assistant.mapper.AssistantMapper;
import id.bni.nara.module.assistant.model.constants.AssistantErrorDetailKeyEnum;
import id.bni.nara.module.assistant.model.constants.AssistantErrorEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentOutcomeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantReplyMessageEnum;
import id.bni.nara.module.assistant.model.constants.EwalletDraftStateEnum;
import id.bni.nara.module.assistant.model.dto.request.AssistantChatRequest;
import id.bni.nara.module.assistant.model.dto.request.AssistantTopupBillInquiryRequest;
import id.bni.nara.module.assistant.model.dto.request.AssistantTopupBillExecuteRequest;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.model.dto.response.AssistantInsufficientBalancePayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantNotFoundPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantTopupBillMultiPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantTopupBillPayload;
import id.bni.nara.module.assistant.model.entity.EwalletTopup;
import id.bni.nara.module.assistant.model.entity.EwalletTopupDraft;
import id.bni.nara.module.assistant.repository.EwalletTopupDraftRepository;
import id.bni.nara.module.assistant.repository.EwalletTopupRepository;
import id.bni.nara.module.assistant.repository.projection.EwalletDraftStateProjection;
import id.bni.nara.module.assistant.repository.projection.EwalletTopupReceiptProjection;
import id.bni.nara.module.assistant.service.AssistantEwalletTopupDraftService;
import id.bni.nara.module.assistant.service.AssistantEwalletTopupService;
import id.bni.nara.module.assistant.validator.EwalletTopupPolicyValidator;
import id.bni.nara.module.auth.service.PinVerificationService;
import id.bni.nara.module.gamification.service.QuestSyncService;
import id.bni.nara.module.transactions.model.constants.LedgerCategoryCodeEnum;
import id.bni.nara.module.transactions.model.constants.LedgerEntryCodeEnum;
import id.bni.nara.module.transactions.model.entity.AccountLedgerEntry;
import id.bni.nara.module.transactions.repository.AccountLedgerEntryRepository;
import id.bni.nara.module.transfers.model.dto.response.TransferReceiptDataDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssistantEwalletTopupServiceUnitTest {

    @Mock
    private EwalletAccountRepository ewalletAccountRepository;
    @Mock
    private EwalletProviderRepository ewalletProviderRepository;
    @Mock
    private EwalletTopupDraftRepository ewalletTopupDraftRepository;
    @Mock
    private EwalletTopupRepository ewalletTopupRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private AccountLedgerEntryRepository accountLedgerEntryRepository;
    @Mock
    private PinVerificationService pinVerificationService;
    @Mock
    private QuestSyncService questSyncService;

    private AssistantEwalletTopupDraftService draftService;
    private AssistantEwalletTopupService service;

    @BeforeEach
    void setUp() {
        AssistantMapper assistantMapper = new AssistantMapper(new AccountMapper());
        EwalletTopupPolicyValidator policyValidator = new EwalletTopupPolicyValidator(new FeeProperties(1500L));
        draftService = new AssistantEwalletTopupDraftService(
                ewalletAccountRepository,
                ewalletProviderRepository,
                ewalletTopupDraftRepository,
                accountRepository,
                assistantMapper,
                policyValidator
        );
        service = new AssistantEwalletTopupService(
                ewalletAccountRepository,
                ewalletProviderRepository,
                ewalletTopupDraftRepository,
                ewalletTopupRepository,
                accountRepository,
                accountLedgerEntryRepository,
                pinVerificationService,
                questSyncService,
                assistantMapper,
                policyValidator
        );
    }

    @Test
    void executeTopupBill_rejectsIdempotencyReplayWithDifferentAmount() {
        EwalletTopupReceiptProjection prev = mock(EwalletTopupReceiptProjection.class);
        when(prev.getAmount()).thenReturn(BigDecimal.valueOf(50_000L));
        when(ewalletTopupRepository.findExecutedReceiptByUserIdAndIdempotencyKey("usr_01", "idem-1"))
                .thenReturn(Optional.of(prev));

        AssistantTopupBillExecuteRequest req = new AssistantTopupBillExecuteRequest(
                "intent_1", "bill_inq_1", "tb_gopay_01", "acc_01", 75_000L, "123456"
        );

        assertThatThrownBy(() -> service.executeTopupBill("usr_01", "idem-1", req, "ses_1", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCodeEnum.DUPLICATE_TRANSACTION);
                    assertThat(be.getMessage()).isEqualTo(AssistantErrorEnum.IDEMPOTENCY_AMOUNT_MISMATCH.getMessage());
                });

        verifyNoInteractions(pinVerificationService, accountRepository);
    }

    @Test
    void executeTopupBill_rejectsOptionIdMismatchAgainstDraftBeforePinVerification() {
        EwalletDraftStateProjection draft = mockActiveDraft("usr_01", "tb_gopay_01", "acc_01", 50_000L, 1500L);
        when(ewalletTopupRepository.findExecutedReceiptByUserIdAndIdempotencyKey("usr_01", "idem-2"))
                .thenReturn(Optional.empty());
        when(ewalletTopupDraftRepository.findDraftStateByTokenHash(anyString()))
                .thenReturn(Optional.of(draft));

        AssistantTopupBillExecuteRequest req = new AssistantTopupBillExecuteRequest(
                "intent_1", "bill_inq_1", "tb_ovo_01", "acc_01", 50_000L, "123456"
        );

        assertThatThrownBy(() -> service.executeTopupBill("usr_01", "idem-2", req, "ses_1", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCodeEnum.VALIDATION_ERROR);
                    assertThat(be.getMessage()).isEqualTo(AssistantErrorEnum.TOPUP_DRAFT_OPTION_MISMATCH.getMessage());
                });

        verifyNoInteractions(pinVerificationService);
    }

    @Test
    void executeTopupBill_rejectsIntentIdMismatchBeforePinVerification() {
        EwalletDraftStateProjection draft = mockActiveDraft("usr_01", "tb_gopay_01", "acc_01", 50_000L, 1500L);
        when(ewalletTopupRepository.findExecutedReceiptByUserIdAndIdempotencyKey("usr_01", "idem-intent"))
                .thenReturn(Optional.empty());
        when(ewalletTopupDraftRepository.findDraftStateByTokenHash(anyString()))
                .thenReturn(Optional.of(draft));

        AssistantTopupBillExecuteRequest req = new AssistantTopupBillExecuteRequest(
                "intent_other", "bill_inq_1", "tb_gopay_01", "acc_01", 50_000L, "123456"
        );

        assertThatThrownBy(() -> service.executeTopupBill("usr_01", "idem-intent", req, "ses_1", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCodeEnum.VALIDATION_ERROR);
                    assertThat(be.getMessage()).isEqualTo(AssistantErrorEnum.TOPUP_DRAFT_INTENT_MISMATCH.getMessage());
                });

        verifyNoInteractions(pinVerificationService);
    }

    @Test
    void executeTopupBill_rejectsFrozenSourceAccount() {
        EwalletDraftStateProjection draft = mockActiveDraft("usr_01", "tb_gopay_01", "acc_01", 50_000L, 1500L);
        when(ewalletTopupRepository.findExecutedReceiptByUserIdAndIdempotencyKey("usr_01", "idem-3"))
                .thenReturn(Optional.empty());
        when(ewalletTopupDraftRepository.findDraftStateByTokenHash(anyString()))
                .thenReturn(Optional.of(draft));
        when(pinVerificationService.verifyPinOrThrow("usr_01", "123456", "ses_1", null, "127.0.0.1", false))
                .thenReturn(WibTimeUtil.nowWib());

        Account frozen = activeAccount("acc_01", 10_000_000L);
        frozen.setStatus(AccountStatusEnum.FROZEN.name());
        when(accountRepository.findByIdAndUserIdForUpdate("acc_01", "usr_01"))
                .thenReturn(Optional.of(frozen));

        AssistantTopupBillExecuteRequest req = new AssistantTopupBillExecuteRequest(
                "intent_1", "bill_inq_1", "tb_gopay_01", "acc_01", 50_000L, "123456"
        );

        assertThatThrownBy(() -> service.executeTopupBill("usr_01", "idem-3", req, "ses_1", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCodeEnum.ACCOUNT_INACTIVE);
                    assertThat(be.getMessage()).isEqualTo(AssistantErrorEnum.SOURCE_ACCOUNT_INACTIVE.getMessage());
                });

        verifyNoInteractions(accountLedgerEntryRepository);
    }

    @Test
    void executeTopupBill_rejectsWalletUnlinkedAfterDraft() {
        EwalletDraftStateProjection draft = mockActiveDraft("usr_01", "tb_gopay_01", "acc_01", 50_000L, 1500L);
        when(ewalletTopupRepository.findExecutedReceiptByUserIdAndIdempotencyKey(eq("usr_01"), anyString()))
                .thenReturn(Optional.empty());
        when(ewalletTopupDraftRepository.findDraftStateByTokenHash(anyString()))
                .thenReturn(Optional.of(draft));
        when(pinVerificationService.verifyPinOrThrow("usr_01", "123456", "ses_1", null, "127.0.0.1", false))
                .thenReturn(WibTimeUtil.nowWib());
        when(accountRepository.findByIdAndUserIdForUpdate("acc_01", "usr_01"))
                .thenReturn(Optional.of(activeAccount("acc_01", 10_000_000L)));
        EwalletAccount unlinked = ewalletAccount("tb_gopay_01", "GOPAY", "GoPay");
        unlinked.setIsLinked(0);
        when(ewalletAccountRepository.findByIdAndUserId("tb_gopay_01", "usr_01")).thenReturn(Optional.of(unlinked));

        AssistantTopupBillExecuteRequest req = new AssistantTopupBillExecuteRequest(
                "intent_1", "bill_inq_1", "tb_gopay_01", "acc_01", 50_000L, "123456"
        );

        assertThatThrownBy(() -> service.executeTopupBill("usr_01", "idem-unlinked", req, "ses_1", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessage(AssistantErrorEnum.EWALLET_ACCOUNT_NOT_FOUND.getMessage());
        verifyNoInteractions(accountLedgerEntryRepository);
    }

    @Test
    void executeTopupBill_rejectsInactiveProviderAndAmountOutsideV6Bounds() {
        EwalletDraftStateProjection draft = mockActiveDraft("usr_01", "tb_gopay_01", "acc_01", 5_000L, 1500L);
        when(ewalletTopupRepository.findExecutedReceiptByUserIdAndIdempotencyKey(eq("usr_01"), anyString()))
                .thenReturn(Optional.empty());
        when(ewalletTopupDraftRepository.findDraftStateByTokenHash(anyString()))
                .thenReturn(Optional.of(draft));
        when(pinVerificationService.verifyPinOrThrow("usr_01", "123456", "ses_1", null, "127.0.0.1", false))
                .thenReturn(WibTimeUtil.nowWib());
        when(accountRepository.findByIdAndUserIdForUpdate("acc_01", "usr_01"))
                .thenReturn(Optional.of(activeAccount("acc_01", 10_000_000L)));
        when(ewalletAccountRepository.findByIdAndUserId("tb_gopay_01", "usr_01"))
                .thenReturn(Optional.of(ewalletAccount("tb_gopay_01", "GOPAY", "GoPay")));

        EwalletProvider inactiveProvider = provider("GOPAY", 0, 1500L, 10_000L, 10_000_000L);
        when(ewalletProviderRepository.findById("GOPAY")).thenReturn(Optional.of(inactiveProvider));

        AssistantTopupBillExecuteRequest req = new AssistantTopupBillExecuteRequest(
                "intent_1", "bill_inq_1", "tb_gopay_01", "acc_01", 5_000L, "123456"
        );

        assertThatThrownBy(() -> service.executeTopupBill("usr_01", "idem-4", req, "ses_1", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCodeEnum.VALIDATION_ERROR);
                    assertThat(be.getMessage()).isEqualTo(AssistantErrorEnum.EWALLET_PROVIDER_INACTIVE.getMessage());
                    assertThat(be.getDetails()).containsEntry(AssistantErrorDetailKeyEnum.PROVIDER_CODE.getKey(), "GOPAY");
                });

        EwalletProvider activeProvider = provider("GOPAY", 1, 1500L, 10_000L, 10_000_000L);
        when(ewalletProviderRepository.findById("GOPAY")).thenReturn(Optional.of(activeProvider));

        assertThatThrownBy(() -> service.executeTopupBill("usr_01", "idem-5", req, "ses_1", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCodeEnum.VALIDATION_ERROR);
                    assertThat(be.getMessage()).isEqualTo(AssistantErrorEnum.TOPUP_AMOUNT_BELOW_MIN.getMessage());
                });
    }

    @Test
    void executeTopupBill_succeedsAtomicallyWithJpaAndLedgerEntries() {
        EwalletDraftStateProjection draft = mockActiveDraft("usr_01", "tb_gopay_01", "acc_01", 50_000L, 1500L);
        when(ewalletTopupRepository.findExecutedReceiptByUserIdAndIdempotencyKey("usr_01", "idem-ok"))
                .thenReturn(Optional.empty());
        when(ewalletTopupDraftRepository.findDraftStateByTokenHash(anyString()))
                .thenReturn(Optional.of(draft));
        when(pinVerificationService.verifyPinOrThrow("usr_01", "123456", "ses_1", null, "127.0.0.1", false))
                .thenReturn(OffsetDateTime.now(WibTimeUtil.WIB_ZONE));

        Account source = activeAccount("acc_01", 12_500_000L);
        EwalletAccount wallet = ewalletAccount("tb_gopay_01", "GOPAY", "GoPay");
        EwalletProvider provider = provider("GOPAY", 1, 0L, 10_000L, 10_000_000L);

        when(accountRepository.findByIdAndUserIdForUpdate("acc_01", "usr_01"))
                .thenReturn(Optional.of(source));
        when(ewalletAccountRepository.findByIdAndUserId("tb_gopay_01", "usr_01"))
                .thenReturn(Optional.of(wallet));
        when(ewalletProviderRepository.findById("GOPAY"))
                .thenReturn(Optional.of(provider));
        when(ewalletTopupRepository.saveAndFlush(any(EwalletTopup.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        AssistantTopupBillExecuteRequest req = new AssistantTopupBillExecuteRequest(
                "intent_1", "bill_inq_1", "tb_gopay_01", "acc_01", 50_000L, "123456"
        );

        TransferReceiptDataDto receipt = service.executeTopupBill("usr_01", "idem-ok", req, "ses_1", "127.0.0.1");

        assertThat(receipt.status()).isEqualTo("SUCCESS");
        assertThat(receipt.amount()).isEqualByComparingTo("50000");
        assertThat(receipt.adminFee()).isEqualByComparingTo("1500");
        assertThat(receipt.totalAmount()).isEqualByComparingTo("51500");
        assertThat(receipt.sourceAccount().remainingBalance()).isEqualByComparingTo("12448500");
        assertThat(wallet.getCachedBalance()).isEqualByComparingTo("200000");

        ArgumentCaptor<AccountLedgerEntry> ledgerCaptor = ArgumentCaptor.forClass(AccountLedgerEntry.class);
        verify(accountLedgerEntryRepository, times(2)).save(ledgerCaptor.capture());
        List<AccountLedgerEntry> entries = ledgerCaptor.getAllValues();
        assertThat(entries).extracting(AccountLedgerEntry::getEntryCode)
                .containsExactly(LedgerEntryCodeEnum.EWALLET_TOPUP.name(), LedgerEntryCodeEnum.EWALLET_FEE.name());

        verify(questSyncService).syncQuestProgress("usr_01", LedgerCategoryCodeEnum.TOPUP.name(), 50_000L);
    }

    @Test
    void handleTopupEwalletIntent_unlinkedGopayRowOffersLinkingLikeDana() {
        var chatReq = new AssistantChatRequest("ses_12", "top up gopay 50rb", null, null, null);
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> noopPersist = mock(BiConsumer.class);
        EwalletAccount gopay = ewalletAccount("tb_gopay_01", "GOPAY", "GoPay");
        gopay.setIsLinked(0);
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr_01", "GOPAY")).thenReturn(List.of(gopay));
        EwalletProvider provider = provider("GOPAY", 1, 1000L, 10_000L, 10_000_000L);
        provider.setProviderName("GoPay");
        when(ewalletProviderRepository.findById("GOPAY")).thenReturn(Optional.of(provider));

        AssistantChatResponse response = draftService.handleTopupEwalletIntent(
                "usr_01", "intent_gopay", chatReq, "GOPAY", null, 50_000L, noopPersist
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.NOT_FOUND.name());
        assertThat(response.replyText()).isEqualTo(AssistantReplyMessageEnum.TOPUP_WALLET_NOT_FOUND_BY_PROVIDER.format("GoPay"));
        AssistantNotFoundPayload payload = (AssistantNotFoundPayload) response.payload();
        assertThat(payload.ewalletProviderCode()).isEqualTo("GOPAY");
        assertThat(payload.ewalletProviderName()).isEqualTo("GoPay");
    }

    @Test
    void handleTopupEwalletIntent_unlinkedKnownProviderOffersLinking() {
        var chatReq = new AssistantChatRequest("ses_11", "top up ovo 50rb", null, null, null);
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> noopPersist = mock(BiConsumer.class);
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr_01", "OVO")).thenReturn(List.of());
        EwalletProvider ovo = provider("OVO", 1, 1000L, 10_000L, 10_000_000L);
        ovo.setProviderName("OVO");
        when(ewalletProviderRepository.findById("OVO")).thenReturn(Optional.of(ovo));

        AssistantChatResponse response = draftService.handleTopupEwalletIntent(
                "usr_01", "intent_ovo", chatReq, "OVO", null, 50_000L, noopPersist
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.NOT_FOUND.name());
        AssistantNotFoundPayload payload = (AssistantNotFoundPayload) response.payload();
        assertThat(payload.ewalletProviderCode()).isEqualTo("OVO");
        assertThat(payload.ewalletProviderName()).isEqualTo("OVO");
    }

    @Test
    void handleTopupEwalletIntent_handlesNotFoundMultiWalletAndMissingAmount() {
        var chatReq = new AssistantChatRequest("ses_10", "isi gopay", null, null, null);
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> noopPersist = mock(BiConsumer.class);

        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr_01", "GOPAY"))
                .thenReturn(List.of());
        AssistantChatResponse notFound = draftService.handleTopupEwalletIntent(
                "usr_01", "intent_nf", chatReq, "GOPAY", null, 50_000L, noopPersist
        );
        assertThat(notFound.intentType()).isEqualTo(AssistantIntentTypeEnum.NOT_FOUND.name());
        assertThat(notFound.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TOPUP_WALLET_NOT_FOUND_BY_PROVIDER.format("GOPAY"));
        assertThat(((AssistantNotFoundPayload) notFound.payload()).queryName()).isEqualTo("GOPAY");
        assertThat(((AssistantNotFoundPayload) notFound.payload()).ewalletProviderCode()).isNull();

        EwalletAccount gopay = ewalletAccount("tb_gopay_01", "GOPAY", "GoPay");
        EwalletAccount ovo = ewalletAccount("tb_ovo_01", "OVO", "OVO");
        when(ewalletAccountRepository.findByUserIdOrderByProviderCodeAsc("usr_01")).thenReturn(List.of(gopay, ovo));
        when(ewalletProviderRepository.findAllById(Set.of("GOPAY", "OVO")))
                .thenReturn(List.of(provider("GOPAY", 1, 1000L, 10_000L, 10_000_000L)));

        AssistantChatResponse multi = draftService.handleTopupEwalletIntent(
                "usr_01", "intent_multi", chatReq, null, null, 50_000L, noopPersist
        );
        assertThat(multi.intentType()).isEqualTo(AssistantIntentTypeEnum.TOPUP_BILL_MULTI.name());
        AssistantTopupBillMultiPayload multiPayload = (AssistantTopupBillMultiPayload) multi.payload();
        assertThat(multiPayload.options()).hasSize(2);
        assertThat(multiPayload.options().get(0).adminFee()).isEqualTo(1000L);
        assertThat(multiPayload.options().get(1).adminFee()).isEqualTo(1500L);

        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr_01", "GOPAY"))
                .thenReturn(List.of(gopay));
        AssistantChatResponse askAmount = draftService.handleTopupEwalletIntent(
                "usr_01", "intent_amt", chatReq, "GOPAY", null, null, noopPersist
        );
        assertThat(askAmount.intentType()).isEqualTo(AssistantIntentTypeEnum.CLARIFICATION.name());
        assertThat(askAmount.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TOPUP_ASK_AMOUNT_CLARIFICATION.format("GoPay", "081200001111"));
        // Remembered so a bare "200rb" reply completes this top-up.
        verify(noopPersist).accept(AssistantIntentOutcomeEnum.TOPUP_AWAITING_AMOUNT.name(), null);
    }

    @Test
    void handleTopupEwalletIntent_resolvesProviderFromAdminAliasesWhenParserFoundNone() {
        EwalletProvider gopay = provider("GOPAY", 1, 1500L, 10_000L, 10_000_000L);
        gopay.setAliasesCsv("gopay,go-pay,dompet hijau");
        EwalletProvider ovo = provider("OVO", 1, 1500L, 10_000L, 10_000_000L);
        ovo.setAliasesCsv("ovo");
        when(ewalletProviderRepository.findAllByOrderByProviderNameAsc()).thenReturn(List.of(gopay, ovo));
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr_01", "GOPAY")).thenReturn(List.of());

        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> noopPersist = mock(BiConsumer.class);
        AssistantChatResponse response = draftService.handleTopupEwalletIntent(
                "usr_01", "intent_alias",
                new AssistantChatRequest("ses_13", "isi dompet hijau 50rb", null, null, null),
                null, null, 50_000L, noopPersist
        );

        assertThat(response.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TOPUP_WALLET_NOT_FOUND_BY_PROVIDER.format("GOPAY"));
    }

    @Test
    void handleTopupEwalletIntent_inactiveProviderIsUnsupportedAndListsTheActiveOnes() {
        EwalletProvider dana = provider("DANA", 0, 0L, 10_000L, 10_000_000L);
        dana.setAliasesCsv("dana");
        dana.setProviderName("DANA");
        EwalletProvider gopay = provider("GOPAY", 1, 1500L, 10_000L, 10_000_000L);
        gopay.setAliasesCsv("gopay");
        gopay.setProviderName("GoPay");
        EwalletProvider ovo = provider("OVO", 1, 1500L, 10_000L, 10_000_000L);
        ovo.setAliasesCsv("ovo");
        when(ewalletProviderRepository.findAllByOrderByProviderNameAsc()).thenReturn(List.of(dana, gopay, ovo));
        when(ewalletProviderRepository.findById("DANA")).thenReturn(Optional.of(dana));

        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> noopPersist = mock(BiConsumer.class);
        AssistantChatResponse response = draftService.handleTopupEwalletIntent(
                "usr_01", "intent_dana",
                new AssistantChatRequest("ses_15", "isi dana 50rb", null, null, null),
                null, null, 50_000L, noopPersist
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.GENERAL_HELP.name());
        assertThat(response.replyText())
                .isEqualTo(AssistantReplyMessageEnum.EWALLET_PROVIDER_UNSUPPORTED.format("DANA", "GoPay, OVO"));
        verifyNoInteractions(ewalletAccountRepository);
    }

    @Test
    void handleTopupEwalletIntent_treatsUnlinkedWalletAsNotFound() {
        EwalletAccount linkAja = ewalletAccount("tb_linkaja_01", "LINKAJA", "LinkAja");
        linkAja.setIsLinked(0);
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr_01", "LINKAJA"))
                .thenReturn(List.of(linkAja));

        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> noopPersist = mock(BiConsumer.class);
        AssistantChatResponse response = draftService.handleTopupEwalletIntent(
                "usr_01", "intent_unlinked",
                new AssistantChatRequest("ses_14", "isi linkaja 50rb", null, null, null),
                "LINKAJA", null, 50_000L, noopPersist
        );

        assertThat(response.replyText())
                .isEqualTo(AssistantReplyMessageEnum.TOPUP_WALLET_NOT_FOUND_BY_PROVIDER.format("LINKAJA"));
    }

    @Test
    void handleTopupEwalletIntent_returnsInsufficientBalanceWithAlternatives() {
        EwalletAccount gopay = ewalletAccount("tb_gopay_01", "GOPAY", "GoPay");
        Account lowPrimary = activeAccount("acc_01", 20_000L);
        Account richSecondary = activeAccount("acc_02", 500_000L);
        richSecondary.setIsPrimary(0);
        richSecondary.setProductName("TAPLUS BISNIS");

        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr_01", "GOPAY"))
                .thenReturn(List.of(gopay));
        when(ewalletProviderRepository.findById("GOPAY"))
                .thenReturn(Optional.of(provider("GOPAY", 1, 1500L, 10_000L, 10_000_000L)));
        when(accountRepository.findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                "usr_01", AccountStatusEnum.ACTIVE.name()
        )).thenReturn(List.of(lowPrimary, richSecondary));

        var chatReq = new AssistantChatRequest("ses_11", "isi gopay 50rb", null, null, null);
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> noopPersist = mock(BiConsumer.class);
        AssistantChatResponse response = draftService.handleTopupEwalletIntent(
                "usr_01", "intent_insuff", chatReq, "GOPAY", null, 50_000L, noopPersist
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.INSUFFICIENT_BALANCE.name());
        AssistantInsufficientBalancePayload payload = (AssistantInsufficientBalancePayload) response.payload();
        assertThat(payload.requiredAmount()).isEqualTo(51_500L);
        assertThat(payload.alternativeSources()).hasSize(1);
        assertThat(payload.alternativeSources().getFirst().id()).isEqualTo("acc_02");
        verifyNoInteractions(noopPersist);
    }

    @Test
    void handleFormTopupInquiry_draftsForTheChosenWalletAndSource() {
        EwalletAccount ovo = ewalletAccount("tb_ovo_01", "OVO", "OVO");
        Account primary = activeAccount("acc_01", 1_000_000L);
        Account second = activeAccount("acc_02", 1_000_000L);
        when(ewalletAccountRepository.findByIdAndUserId("tb_ovo_01", "usr_01")).thenReturn(Optional.of(ovo));
        when(ewalletProviderRepository.findById("OVO"))
                .thenReturn(Optional.of(provider("OVO", 1, 1000L, 10_000L, 10_000_000L)));
        when(accountRepository.findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                "usr_01", AccountStatusEnum.ACTIVE.name()
        )).thenReturn(List.of(primary, second));
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persistIntentNow = mock(BiConsumer.class);

        AssistantChatResponse response = draftService.handleFormTopupInquiry(
                "usr_01", "intent_form", new AssistantTopupBillInquiryRequest(" tb_ovo_01 ", "acc_02", 50_000L), persistIntentNow
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.TOPUP_BILL_INTENT.name());
        AssistantTopupBillPayload payload = (AssistantTopupBillPayload) response.payload();
        assertThat(payload.option().id()).isEqualTo("tb_ovo_01");
        assertThat(payload.sourceAccount().id()).isEqualTo("acc_02");
        assertThat(payload.option().adminFee()).isEqualTo(1000L);
        verify(persistIntentNow).accept(AssistantIntentTypeEnum.TOPUP_BILL_INTENT.name(), null);
    }

    @Test
    void handleFormTopupInquiry_rejectsWalletOfAnotherUser() {
        when(ewalletAccountRepository.findByIdAndUserId("tb_x", "usr_01")).thenReturn(Optional.empty());
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persistIntentNow = mock(BiConsumer.class);

        assertThatThrownBy(() -> draftService.handleFormTopupInquiry(
                "usr_01", "intent_x", new AssistantTopupBillInquiryRequest("tb_x", "acc_01", 50_000L), persistIntentNow
        )).hasMessage(AssistantErrorEnum.EWALLET_ACCOUNT_NOT_FOUND.getMessage());
        verifyNoInteractions(persistIntentNow, ewalletTopupDraftRepository);
    }

    @Test
    void handleFormTopupInquiry_rejectsSourceAccountNotOwnedOrInactive() {
        EwalletAccount ovo = ewalletAccount("tb_ovo_01", "OVO", "OVO");
        when(ewalletAccountRepository.findByIdAndUserId("tb_ovo_01", "usr_01")).thenReturn(Optional.of(ovo));
        when(accountRepository.findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                "usr_01", AccountStatusEnum.ACTIVE.name()
        )).thenReturn(List.of(activeAccount("acc_01", 1_000_000L)));
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persistIntentNow = mock(BiConsumer.class);

        assertThatThrownBy(() -> draftService.handleFormTopupInquiry(
                "usr_01", "intent_y", new AssistantTopupBillInquiryRequest("tb_ovo_01", "acc_other", 50_000L), persistIntentNow
        )).hasMessage(AssistantErrorEnum.SOURCE_ACCOUNT_INVALID.getMessage());
        verifyNoInteractions(persistIntentNow, ewalletTopupDraftRepository);
    }

    @Test
    void handleTopupEwalletIntent_createsDraftAndPersistsIntentLogOnHappyPath() {
        EwalletAccount gopay = ewalletAccount("tb_gopay_01", "GOPAY", "GoPay");
        Account primary = activeAccount("acc_01", 1_000_000L);

        when(ewalletAccountRepository.findByIdAndUserId("tb_gopay_01", "usr_01")).thenReturn(Optional.of(gopay));
        when(ewalletProviderRepository.findById("GOPAY"))
                .thenReturn(Optional.of(provider("GOPAY", 1, 2000L, 10_000L, 10_000_000L)));
        when(accountRepository.findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                "usr_01", AccountStatusEnum.ACTIVE.name()
        )).thenReturn(List.of(primary));

        var chatReq = new AssistantChatRequest("ses_12", "isi gopay 100rb", null, "tb_gopay_01", null);
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persistIntentNow = mock(BiConsumer.class);

        AssistantChatResponse response = draftService.handleTopupEwalletIntent(
                "usr_01", "intent_ok", chatReq, "GOPAY", null, 100_000L, persistIntentNow
        );

        assertThat(response.intentType()).isEqualTo(AssistantIntentTypeEnum.TOPUP_BILL_INTENT.name());
        verify(persistIntentNow).accept(AssistantIntentTypeEnum.TOPUP_BILL_INTENT.name(), null);

        AssistantTopupBillPayload payload = (AssistantTopupBillPayload) response.payload();
        assertThat(payload.amount()).isEqualTo(100_000L);
        assertThat(payload.option().adminFee()).isEqualTo(2000L);
        assertThat(payload.inquiryToken()).startsWith("bill_inq_");

        ArgumentCaptor<EwalletTopupDraft> draftCaptor = ArgumentCaptor.forClass(EwalletTopupDraft.class);
        InOrder order = inOrder(persistIntentNow, ewalletTopupDraftRepository);
        order.verify(persistIntentNow).accept(AssistantIntentTypeEnum.TOPUP_BILL_INTENT.name(), null);
        order.verify(ewalletTopupDraftRepository).save(draftCaptor.capture());

        EwalletTopupDraft savedDraft = draftCaptor.getValue();
        assertThat(savedDraft.getIntentId()).isEqualTo("intent_ok");
        assertThat(savedDraft.getEwalletAccountId()).isEqualTo("tb_gopay_01");
        assertThat(savedDraft.getSourceAccountId()).isEqualTo("acc_01");
        assertThat(savedDraft.getAmount()).isEqualByComparingTo("100000");
        assertThat(savedDraft.getFeeAmount()).isEqualByComparingTo("2000");
    }

    private EwalletDraftStateProjection mockActiveDraft(
            String userId, String walletId, String sourceId, long amount, long fee
    ) {
        EwalletDraftStateProjection draft = mock(EwalletDraftStateProjection.class);
        lenient().when(draft.getId()).thenReturn("ewd_01");
        lenient().when(draft.getUserId()).thenReturn(userId);
        lenient().when(draft.getEwalletAccountId()).thenReturn(walletId);
        lenient().when(draft.getSourceAccountId()).thenReturn(sourceId);
        lenient().when(draft.getIntentId()).thenReturn("intent_1");
        lenient().when(draft.getAmount()).thenReturn(BigDecimal.valueOf(amount));
        lenient().when(draft.getFeeAmount()).thenReturn(BigDecimal.valueOf(fee));
        lenient().when(draft.getDraftState()).thenReturn(EwalletDraftStateEnum.ACTIVE.name());
        return draft;
    }

    private Account activeAccount(String id, long balance) {
        Account acc = new Account();
        acc.setId(id);
        acc.setUserId("usr_01");
        acc.setAccountNumber("1000000001");
        acc.setProductName("TAPLUS BNI");
        acc.setStatus(AccountStatusEnum.ACTIVE.name());
        acc.setIsPrimary(1);
        acc.setEffectiveBalance(BigDecimal.valueOf(balance));
        return acc;
    }

    private EwalletAccount ewalletAccount(String id, String code, String name) {
        EwalletAccount ew = new EwalletAccount();
        ew.setId(id);
        ew.setUserId("usr_01");
        ew.setProviderCode(code);
        ew.setProviderName(name);
        ew.setPhoneNumber("081200001111");
        ew.setCachedBalance(BigDecimal.valueOf(150_000L));
        return ew;
    }

    private EwalletProvider provider(String code, int active, long fee, long min, long max) {
        EwalletProvider p = new EwalletProvider();
        p.setProviderCode(code);
        p.setProviderName(code);
        p.setIsActive(active);
        p.setAdminFee(BigDecimal.valueOf(fee));
        p.setMinTopupAmount(BigDecimal.valueOf(min));
        p.setMaxTopupAmount(BigDecimal.valueOf(max));
        return p;
    }

    @Test
    void handleTopupEwalletIntent_neverSwapsSomeoneElsesWalletForTheUsersOwn() {
        @SuppressWarnings("unchecked")
        BiConsumer<String, AssistantPayload> persist = mock(BiConsumer.class);
        EwalletAccount gopay = ewalletAccount("tb_gopay_01", "GOPAY", "GoPay");
        gopay.setPhoneNumber("081200001111");
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr_01", "GOPAY")).thenReturn(List.of(gopay));

        for (String other : new String[]{"isi gopay istriku 50rb", "topup gopay 50rb buat adik", "isiin mama gopay 50rb",
                "isi gopay ke dewi 50rb", "gopay nomor temen 085211112222 isi 50rb", "isi gopay 0852-1111-2222 50rb"}) {
            AssistantChatResponse response = draftService.handleTopupEwalletIntent("usr_01", "i1",
                    new AssistantChatRequest("ses_o", other, null, null, null), "GOPAY", null, 50_000L, persist);
            assertThat(response.replyText()).as(other).contains("belum bisa ke e-wallet orang lain");
        }
        verifyNoInteractions(ewalletTopupDraftRepository);

        // The user's own wallet, however it is written, still goes on to the amount question.
        for (String own : new String[]{"isi gopay ke 081200001111", "isi gopay ke +62 812-0000-1111", "isi gopay ke nomor aku yang biasa",
                "isi gopay buat ongkos ke kampus", "isi gopay buat beli kado mama", "isi saldo ke gopay"}) {
            AssistantChatResponse response = draftService.handleTopupEwalletIntent("usr_01", "i2",
                    new AssistantChatRequest("ses_o", own, null, null, null), "GOPAY", null, null, persist);
            assertThat(response.intentType()).as(own).isEqualTo(AssistantIntentTypeEnum.CLARIFICATION.name());
        }
    }

    @Test
    void describeLimits_readsTheProviderMaster() {
        EwalletProvider gopay = provider("GOPAY", 1, 2_000L, 20_000L, 5_000_000L);
        gopay.setProviderName("GoPay");
        when(ewalletProviderRepository.findAllByOrderByProviderNameAsc()).thenReturn(List.of(gopay));
        when(ewalletProviderRepository.findById("GOPAY")).thenReturn(Optional.of(gopay));

        assertThat(draftService.describeLimits("minimal topup gopay berapa").orElseThrow().replyText())
                .contains("GoPay minimal Rp20.000", "maksimal Rp5.000.000", "biaya admin Rp2.000");
    }
}
