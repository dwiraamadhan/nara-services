package id.bni.nara.module.assistant.service;

import id.bni.nara.common.util.CryptoHashUtil;
import id.bni.nara.common.util.WibTimeUtil;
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
import id.bni.nara.module.assistant.model.constants.AssistantIdPrefixEnum;
import id.bni.nara.module.assistant.model.dto.request.AssistantTopupBillExecuteRequest;
import id.bni.nara.module.assistant.model.entity.EwalletTopup;
import id.bni.nara.module.assistant.repository.EwalletTopupDraftRepository;
import id.bni.nara.module.assistant.repository.EwalletTopupRepository;
import id.bni.nara.module.assistant.repository.projection.EwalletDraftStateProjection;
import id.bni.nara.module.assistant.validator.EwalletTopupPolicyValidator;
import id.bni.nara.module.auth.service.PinVerificationService;
import id.bni.nara.module.gamification.service.QuestSyncService;
import id.bni.nara.module.transactions.model.constants.LedgerCategoryCodeEnum;
import id.bni.nara.module.transactions.model.constants.LedgerEntryCodeEnum;
import id.bni.nara.module.transactions.repository.AccountLedgerEntryRepository;
import id.bni.nara.module.transfers.model.dto.response.TransferReceiptDataDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;

/**
 * Executes atomic e-wallet top-up settlements after HITL PIN verification.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssistantEwalletTopupService {

    private static final String TOPUP_LEDGER_DESCRIPTION = "E-Wallet";
    private static final String TOPUP_FEE_LEDGER_DESCRIPTION = "Biaya Admin E-Wallet";
    private static final String TOPUP_FEE_MERCHANT_SUFFIX = " TOPUP FEE";
    private static final String MERCHANT_SEPARATOR = " · ";

    private final EwalletAccountRepository ewalletAccountRepository;
    private final EwalletProviderRepository ewalletProviderRepository;
    private final EwalletTopupDraftRepository ewalletTopupDraftRepository;
    private final EwalletTopupRepository ewalletTopupRepository;
    private final AccountRepository accountRepository;
    private final AccountLedgerEntryRepository accountLedgerEntryRepository;
    private final PinVerificationService pinVerificationService;
    private final QuestSyncService questSyncService;
    private final AssistantMapper assistantMapper;
    private final EwalletTopupPolicyValidator ewalletTopupPolicyValidator;

    @Transactional
    public TransferReceiptDataDto executeTopupBill(
            String userId,
            String idempotencyKey,
            AssistantTopupBillExecuteRequest executeRequest,
            String sessionId,
            String ipAddress
    ) {
        String normalizedIdempotencyKey = requireNormalizedIdempotencyKey(idempotencyKey);
        BigDecimal requestedAmount = BigDecimal.valueOf(executeRequest.amount());

        Optional<TransferReceiptDataDto> replayReceipt =
                findIdempotentReplayReceipt(userId, normalizedIdempotencyKey, requestedAmount);
        if (replayReceipt.isPresent()) {
            return replayReceipt.get();
        }

        EwalletDraftStateProjection draft = loadAndValidateDraft(userId, executeRequest, requestedAmount);
        OffsetDateTime pinVerifiedAt = pinVerificationService.verifyPinOrThrow(
                userId, executeRequest.pin(), sessionId, null, ipAddress, false
        );

        Account sourceAccount = lockActiveSourceAccount(userId, executeRequest.sourceAccountId());
        EwalletAccount targetWallet = loadTargetWallet(userId, draft.getEwalletAccountId());

        EwalletProvider provider = ewalletProviderRepository.findById(targetWallet.getProviderCode()).orElse(null);
        ewalletTopupPolicyValidator.validateProviderPolicy(targetWallet.getProviderCode(), provider, requestedAmount);

        BigDecimal feeAmount = ewalletTopupPolicyValidator.resolveDraftFee(draft, provider);
        BigDecimal totalAmount = requestedAmount.add(feeAmount);
        ewalletTopupPolicyValidator.ensureSufficientBalance(sourceAccount.getEffectiveBalance(), totalAmount);

        OffsetDateTime executedAt = WibTimeUtil.nowWib();
        BigDecimal remainingBalance = debitSourceAccount(sourceAccount, totalAmount, executedAt);
        creditEwalletCachedBalance(targetWallet, requestedAmount, executedAt);

        String topupId = AssistantIdPrefixEnum.EWALLET_TOPUP.getPrefix() + CryptoHashUtil.newUuid().substring(0, 12);
        String refId = CryptoHashUtil.generateTransactionRefId();

        persistTopupRecord(assistantMapper.toEwalletTopup(
                topupId,
                refId,
                userId,
                draft,
                targetWallet,
                sourceAccount,
                requestedAmount,
                feeAmount,
                normalizedIdempotencyKey,
                pinVerifiedAt,
                executedAt
        ));

        recordTopupLedgerEntries(
                sourceAccount.getId(),
                topupId,
                targetWallet,
                requestedAmount,
                feeAmount,
                remainingBalance,
                executedAt
        );
        questSyncService.syncQuestProgress(userId, LedgerCategoryCodeEnum.TOPUP.name(), executeRequest.amount());

        log.info("[AssistantTopup] Executed topupId={}, refId={}, provider={}, amount={}, fee={}",
                topupId, refId, targetWallet.getProviderCode(), requestedAmount, feeAmount);

        return assistantMapper.toTransferReceiptDataDto(
                refId,
                executedAt,
                requestedAmount,
                feeAmount,
                totalAmount,
                targetWallet,
                sourceAccount,
                remainingBalance
        );
    }

    private String requireNormalizedIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw AssistantErrorEnum.IDEMPOTENCY_KEY_REQUIRED.toException();
        }
        return idempotencyKey.trim();
    }

    private Optional<TransferReceiptDataDto> findIdempotentReplayReceipt(
            String userId,
            String normalizedIdempotencyKey,
            BigDecimal requestedAmount
    ) {
        return ewalletTopupRepository.findExecutedReceiptByUserIdAndIdempotencyKey(userId, normalizedIdempotencyKey)
                .map(existingReceipt -> {
                    if (existingReceipt.getAmount() != null
                            && existingReceipt.getAmount().compareTo(requestedAmount) != 0) {
                        throw AssistantErrorEnum.IDEMPOTENCY_AMOUNT_MISMATCH.toException(Map.of(
                                AssistantErrorDetailKeyEnum.EXPECTED_AMOUNT.getKey(), existingReceipt.getAmount(),
                                AssistantErrorDetailKeyEnum.REQUESTED_AMOUNT.getKey(), requestedAmount
                        ));
                    }
                    return assistantMapper.toTransferReceiptDataDto(existingReceipt);
                });
    }

    private EwalletDraftStateProjection loadAndValidateDraft(
            String userId,
            AssistantTopupBillExecuteRequest executeRequest,
            BigDecimal requestedAmount
    ) {
        String tokenHash = CryptoHashUtil.sha256Hex(executeRequest.inquiryToken().trim());
        EwalletDraftStateProjection draft = ewalletTopupDraftRepository.findDraftStateByTokenHash(tokenHash)
                .orElseThrow(AssistantErrorEnum.TOPUP_TOKEN_NOT_FOUND::toException);
        ewalletTopupPolicyValidator.validateDraftEligibility(userId, executeRequest, requestedAmount, draft);
        return draft;
    }

    private Account lockActiveSourceAccount(String userId, String sourceAccountId) {
        Account sourceAccount = accountRepository.findByIdAndUserIdForUpdate(sourceAccountId.trim(), userId)
                .orElseThrow(AssistantErrorEnum.SOURCE_ACCOUNT_INVALID::toException);
        if (!AccountStatusEnum.ACTIVE.name().equals(sourceAccount.getStatus())) {
            throw AssistantErrorEnum.SOURCE_ACCOUNT_INACTIVE.toException();
        }
        return sourceAccount;
    }

    private EwalletAccount loadTargetWallet(String userId, String ewalletAccountId) {
        // A wallet unlinked after the draft was made must not receive the top-up.
        return ewalletAccountRepository.findByIdAndUserId(ewalletAccountId, userId)
                .filter(EwalletAccount::isLinkedAccount)
                .orElseThrow(AssistantErrorEnum.EWALLET_ACCOUNT_NOT_FOUND::toException);
    }

    private BigDecimal debitSourceAccount(Account sourceAccount, BigDecimal totalAmount, OffsetDateTime executedAt) {
        BigDecimal remainingBalance = sourceAccount.getEffectiveBalance().subtract(totalAmount);
        sourceAccount.setEffectiveBalance(remainingBalance);
        sourceAccount.setUpdatedAt(executedAt);
        accountRepository.save(sourceAccount);
        return remainingBalance;
    }

    private void creditEwalletCachedBalance(
            EwalletAccount targetWallet,
            BigDecimal requestedAmount,
            OffsetDateTime executedAt
    ) {
        targetWallet.setCachedBalance(targetWallet.getCachedBalance().add(requestedAmount));
        targetWallet.setLastToppedUpAt(executedAt);
        targetWallet.setUpdatedAt(executedAt);
        ewalletAccountRepository.save(targetWallet);
    }

    private void persistTopupRecord(EwalletTopup topupRecord) {
        try {
            ewalletTopupRepository.saveAndFlush(topupRecord);
        } catch (DataIntegrityViolationException ex) {
            throw AssistantErrorEnum.DUPLICATE_TOPUP.toException();
        }
    }

    private void recordTopupLedgerEntries(
            String sourceAccountId,
            String topupId,
            EwalletAccount wallet,
            BigDecimal topupAmount,
            BigDecimal feeAmount,
            BigDecimal remainingBalance,
            OffsetDateTime executedAt
    ) {
        String label = wallet.getProviderCode() + MERCHANT_SEPARATOR + wallet.getPhoneNumber();
        saveLedgerDebitEntry(
                sourceAccountId,
                topupId,
                LedgerEntryCodeEnum.EWALLET_TOPUP,
                LedgerCategoryCodeEnum.TOPUP,
                label,
                TOPUP_LEDGER_DESCRIPTION,
                topupAmount,
                remainingBalance.add(feeAmount),
                executedAt
        );
        if (feeAmount.compareTo(BigDecimal.ZERO) > 0) {
            saveLedgerDebitEntry(
                    sourceAccountId,
                    topupId,
                    LedgerEntryCodeEnum.EWALLET_FEE,
                    LedgerCategoryCodeEnum.FEE,
                    wallet.getProviderCode() + TOPUP_FEE_MERCHANT_SUFFIX,
                    TOPUP_FEE_LEDGER_DESCRIPTION,
                    feeAmount,
                    remainingBalance,
                    executedAt
            );
        }
    }

    private void saveLedgerDebitEntry(
            String accountId,
            String ewalletTopupId,
            LedgerEntryCodeEnum entryCode,
            LedgerCategoryCodeEnum categoryCode,
            String merchantName,
            String description,
            BigDecimal amount,
            BigDecimal balanceAfter,
            OffsetDateTime createdAt
    ) {
        accountLedgerEntryRepository.save(assistantMapper.toTopupLedgerDebitEntry(
                accountId, ewalletTopupId, entryCode, categoryCode,
                merchantName, description, amount, balanceAfter, createdAt
        ));
    }
}
