package id.bni.nara.module.transfers.service;

import id.bni.nara.common.constants.CurrencyCodeEnum;
import id.bni.nara.common.util.AccountMaskingUtil;
import id.bni.nara.common.util.CryptoHashUtil;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.accounts.model.constants.AccountStatusEnum;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.auth.service.PinVerificationService;
import id.bni.nara.module.gamification.service.QuestSyncService;
import id.bni.nara.module.transfers.mapper.TransferMapper;
import id.bni.nara.module.transactions.model.constants.LedgerCategoryCodeEnum;
import id.bni.nara.module.transfers.model.constants.TransferDraftStateEnum;
import id.bni.nara.module.transfers.model.constants.TransferErrorDetailKeyEnum;
import id.bni.nara.module.transfers.model.constants.TransferErrorEnum;
import id.bni.nara.module.transfers.model.constants.TransferFlagEnum;
import id.bni.nara.module.transfers.model.constants.TransferIdPrefixEnum;
import id.bni.nara.module.transfers.model.constants.TransferMethodCodeEnum;
import id.bni.nara.module.transfers.model.constants.TransferPolicyEnum;
import id.bni.nara.module.transfers.model.constants.TransferPurposeEnum;
import id.bni.nara.module.transfers.model.constants.TransferStatusEnum;
import id.bni.nara.module.transfers.model.dto.internal.ResolvedTransferDestination;
import id.bni.nara.module.transfers.model.dto.request.TransferExecuteRequest;
import id.bni.nara.module.transfers.model.dto.request.TransferInquiryRequest;
import id.bni.nara.module.transfers.model.dto.response.BankItemDto;
import id.bni.nara.module.transfers.model.dto.response.TransferInquiryDataDto;
import id.bni.nara.module.transfers.model.dto.response.TransferMethodOptionDto;
import id.bni.nara.module.transfers.model.dto.response.TransferReceiptDataDto;
import id.bni.nara.module.transfers.model.entity.Bank;
import id.bni.nara.module.transfers.model.entity.Transfer;
import id.bni.nara.module.transfers.model.entity.TransferDraft;
import id.bni.nara.module.transfers.model.entity.TransferMethod;
import id.bni.nara.module.transfers.repository.BankRepository;
import id.bni.nara.module.transfers.repository.TransferDraftRepository;
import id.bni.nara.module.transfers.repository.TransferMethodRepository;
import id.bni.nara.module.transfers.repository.TransferRepository;
import id.bni.nara.module.transfers.repository.projection.TransferDraftStateProjection;
import id.bni.nara.module.transfers.repository.projection.TransferReceiptProjection;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransfersService {

    private final BankRepository bankRepository;
    private final TransferMethodRepository transferMethodRepository;
    private final TransferDraftRepository transferDraftRepository;
    private final TransferRepository transferRepository;
    private final AccountRepository accountRepository;
    private final PinVerificationService pinVerificationService;
    private final QuestSyncService questSyncService;
    private final TransferRecipientService transferRecipientService;
    private final TransferLedgerService transferLedgerService;
    private final TransferMapper transferMapper;

    @Transactional(readOnly = true)
    public List<BankItemDto> getSupportedBanks() {
        return bankRepository
                .findByIsActiveOrderByIsHomeBankDescBankNameAsc(TransferFlagEnum.ACTIVE.getValue())
                .stream()
                .map(transferMapper::toBankItemDto)
                .toList();
    }

    @Transactional
    public TransferInquiryDataDto inquiryTransfer(String userId, TransferInquiryRequest inquiryRequest) {
        ResolvedTransferDestination destination = transferRecipientService
                .resolveInquiryDestination(userId, inquiryRequest);

        return createTransferDraftInternal(
                userId,
                null,
                destination.recipientId(),
                null,
                destination.bankCode(),
                destination.accountNumber(),
                destination.holderName(),
                inquiryRequest.transferMethod(),
                null,
                destination.proxyInternalMatch()
        );
    }

    @Transactional
    public TransferInquiryDataDto createTransferDraft(
            String userId,
            String intentId,
            String recipientId,
            String sourceAccountId,
            String bankCode,
            String accountNumber,
            String holderName,
            String preferredMethod,
            BigDecimal amount
    ) {
        return createTransferDraftInternal(
                userId, intentId, recipientId, sourceAccountId, bankCode,
                accountNumber, holderName, preferredMethod, amount, false
        );
    }

    private TransferInquiryDataDto createTransferDraftInternal(
            String userId,
            String intentId,
            String recipientId,
            String sourceAccountId,
            String bankCode,
            String accountNumber,
            String holderName,
            String preferredMethod,
            BigDecimal amount,
            boolean maskDisplayAccountNumber
    ) {
        Bank destinationBank = bankRepository
                .findByBankCodeAndIsActive(bankCode, TransferFlagEnum.ACTIVE.getValue())
                .orElseThrow(TransferErrorEnum.DESTINATION_BANK_NOT_FOUND::toException);

        boolean isHomeBank = destinationBank.isHomeBankFlag();
        List<TransferMethodOptionDto> availableMethods = buildAvailableMethods(isHomeBank);
        String resolvedMethod = resolveInquiryMethodCode(preferredMethod, isHomeBank);
        BigDecimal feeAmount = resolveMethodFee(resolvedMethod);

        String inquiryToken = TransferIdPrefixEnum.INQUIRY_TOKEN.getPrefix() + CryptoHashUtil.randomTokenHex(12);
        OffsetDateTime now = WibTimeUtil.nowWib();
        OffsetDateTime expiresAt = now.plusMinutes(TransferPolicyEnum.DRAFT_TTL_MINUTES.getValue());

        TransferDraft draft = TransferDraft.builder()
                .id(TransferIdPrefixEnum.DRAFT.getPrefix() + CryptoHashUtil.newUuid().substring(0, 12))
                .tokenHash(CryptoHashUtil.sha256Hex(inquiryToken))
                .userId(userId)
                .intentId(intentId)
                .recipientId(recipientId)
                .sourceAccountId(sourceAccountId)
                .destBankCode(bankCode)
                .methodCode(resolvedMethod)
                .destAccountNumber(accountNumber)
                .destAccountHolderName(holderName)
                .switchInquiryRef(TransferIdPrefixEnum.INQUIRY_REF.getPrefix() + WibTimeUtil.refPrefixNow())
                .amount(amount)
                .feeAmount(feeAmount)
                .expiresAt(expiresAt)
                .createdAt(now)
                .build();
        transferDraftRepository.save(draft);

        String displayAccountNumber = maskDisplayAccountNumber
                ? AccountMaskingUtil.maskAccountNumber(accountNumber)
                : accountNumber;

        return transferMapper.toTransferInquiryDataDto(
                inquiryToken,
                expiresAt,
                holderName,
                destinationBank,
                displayAccountNumber,
                availableMethods
        );
    }

    @Transactional
    public TransferReceiptDataDto executeTransfer(
            String userId,
            String idempotencyKey,
            TransferExecuteRequest executeRequest,
            String sessionId,
            String clientIpAddress
    ) {
        String normalizedIdempotencyKey = requireNonBlankIdempotencyKey(idempotencyKey);

        Optional<TransferReceiptDataDto> idempotentReplay = findIdempotentReplay(
                userId,
                normalizedIdempotencyKey,
                executeRequest.amount()
        );

        if (idempotentReplay.isPresent()) {
            return idempotentReplay.get();
        }

        TransferDraftStateProjection activeDraft = loadAndValidateActiveDraft(
                userId,
                executeRequest.inquiryToken(),
                executeRequest.sourceAccountId().trim(),
                executeRequest.amount()
        );

        String methodCode = executeRequest.transferMethod().trim().toUpperCase();
        TransferMethod transferMethod = validateMethodAndLimits(
                methodCode, activeDraft.isHomeBankFlag(), executeRequest.amount());
        BigDecimal adminFee = transferMethod.getFeeAmount() != null
                ? transferMethod.getFeeAmount()
                : BigDecimal.ZERO;

        OffsetDateTime pinVerifiedAt = pinVerificationService.verifyPinOrThrow(
                userId,
                executeRequest.pin(),
                sessionId,
                activeDraft.getId(),
                clientIpAddress,
                false
        );

        Account sourceAccount = lockOwnedSourceAccount(
                executeRequest.sourceAccountId().trim(), userId);

        OffsetDateTime executedAt = WibTimeUtil.nowWib();
        ensureWithinDailyTransferLimit(sourceAccount, executeRequest.amount(), executedAt);

        BigDecimal totalDebitAmount = executeRequest.amount().add(adminFee);
        ensureSufficientBalance(sourceAccount.getEffectiveBalance(), totalDebitAmount);

        BigDecimal remainingBalance = sourceAccount.getEffectiveBalance().subtract(totalDebitAmount);
        sourceAccount.setEffectiveBalance(remainingBalance);
        sourceAccount.setUpdatedAt(executedAt);
        accountRepository.save(sourceAccount);

        Transfer transfer = persistTransferRecord(
                userId,
                activeDraft.getId(),
                sourceAccount.getId(),
                methodCode,
                executeRequest,
                adminFee,
                normalizedIdempotencyKey,
                pinVerifiedAt,
                executedAt
        );

        transferLedgerService.recordStatusHistories(transfer.getId(), executedAt);
        transferLedgerService.recordTransferLedgerEntries(
                sourceAccount.getId(),
                transfer.getId(),
                methodCode,
                activeDraft.getBankName(),
                activeDraft.getDestAccountHolderName(),
                executeRequest.amount(),
                adminFee,
                remainingBalance,
                executedAt
        );

        boolean isSavedRecipient = transferRecipientService.recordOrUpdateAfterTransfer(
                userId,
                activeDraft.getRecipientId(),
                activeDraft.getDestBankCode(),
                activeDraft.getDestAccountNumber(),
                activeDraft.getDestAccountHolderName(),
                executedAt
        );

        questSyncService.syncQuestProgress(
                userId, LedgerCategoryCodeEnum.OUTGOING_TRANSFER.name(), executeRequest.amount().longValue());

        return transferMapper.toTransferReceiptDataDto(
                transfer.getRefId(),
                executedAt,
                executeRequest.amount(),
                adminFee,
                totalDebitAmount,
                activeDraft.getDestAccountHolderName(),
                activeDraft.getBankName(),
                activeDraft.getDestAccountNumber(),
                isSavedRecipient,
                sourceAccount,
                remainingBalance
        );
    }

    @Transactional(readOnly = true)
    public List<TransferMethodOptionDto> buildAvailableMethods(boolean isHomeBank) {
        return transferMethodRepository
                .findByIsActiveOrderByFeeAmountAsc(TransferFlagEnum.ACTIVE.getValue())
                .stream()
                .filter(method -> isHomeBank || !TransferMethodCodeEnum.INTERNAL.name().equals(method.getMethodCode()))
                .map(transferMapper::toTransferMethodOptionDto)
                .toList();
    }

    /** Active methods with their fee and per-transaction limits, cheapest first. */
    @Transactional(readOnly = true)
    public List<TransferMethod> findActiveMethods() {
        return transferMethodRepository.findByIsActiveOrderByFeeAmountAsc(TransferFlagEnum.ACTIVE.getValue());
    }

    @Transactional(readOnly = true)
    public BigDecimal resolveMethodFee(String methodCode) {
        return transferMethodRepository
                .findByMethodCodeAndIsActive(methodCode, TransferFlagEnum.ACTIVE.getValue())
                .map(method -> method.getFeeAmount() != null ? method.getFeeAmount() : BigDecimal.ZERO)
                .orElseThrow(() -> TransferErrorEnum.UNSUPPORTED_TRANSFER_METHOD.toExceptionWithSuffix(methodCode));
    }

    @Transactional(readOnly = true)
    public boolean isHomeBank(String bankCode) {
        if (bankCode == null || bankCode.isBlank()) {
            return false;
        }
        return bankRepository
                .findByBankCodeAndIsActive(bankCode.trim(), TransferFlagEnum.ACTIVE.getValue())
                .map(Bank::isHomeBankFlag)
                .orElse(false);
    }

    private String resolveInquiryMethodCode(String preferredMethod, boolean isHomeBank) {
        if (preferredMethod == null || preferredMethod.isBlank()) {
            return isHomeBank ? TransferMethodCodeEnum.INTERNAL.name() : TransferMethodCodeEnum.BI_FAST.name();
        }
        String normalized = preferredMethod.trim().toUpperCase();
        if (!isHomeBank && TransferMethodCodeEnum.INTERNAL.name().equals(normalized)) {
            return TransferMethodCodeEnum.BI_FAST.name();
        }
        return normalized;
    }

    private String requireNonBlankIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw TransferErrorEnum.IDEMPOTENCY_KEY_REQUIRED.toException();
        }
        return idempotencyKey.trim();
    }

    private Optional<TransferReceiptDataDto> findIdempotentReplay(
            String userId,
            String idempotencyKey,
            BigDecimal requestedAmount
    ) {
        Optional<TransferReceiptProjection> previousOpt = transferRepository
                .findExecutedReceiptByUserIdAndIdempotencyKey(userId, idempotencyKey);
        if (previousOpt.isEmpty()) {
            return Optional.empty();
        }

        TransferReceiptProjection previous = previousOpt.get();
        BigDecimal previousAmount = previous.getAmount() != null ? previous.getAmount() : BigDecimal.ZERO;
        if (previousAmount.compareTo(requestedAmount) != 0) {
            throw TransferErrorEnum.IDEMPOTENCY_AMOUNT_MISMATCH.toException(
                    Map.of(TransferErrorDetailKeyEnum.REF_ID.getKey(), previous.getRefId()));
        }
        return Optional.of(transferMapper.toTransferReceiptDataDto(previous));
    }

    private TransferDraftStateProjection loadAndValidateActiveDraft(
            String userId,
            String rawInquiryToken,
            String requestedSourceAccountId,
            BigDecimal requestedAmount
    ) {
        String tokenHash = CryptoHashUtil.sha256Hex(rawInquiryToken.trim());
        TransferDraftStateProjection draft = transferDraftRepository.findDraftStateByTokenHash(tokenHash)
                .orElseThrow(TransferErrorEnum.INQUIRY_TOKEN_NOT_FOUND::toException);

        if (!userId.equals(draft.getUserId())) {
            throw TransferErrorEnum.INQUIRY_TOKEN_FORBIDDEN.toException();
        }

        switch (TransferDraftStateEnum.from(draft.getDraftState())) {
            case USED -> throw TransferErrorEnum.DRAFT_ALREADY_USED.toException();
            case EXPIRED, CANCELLED -> throw TransferErrorEnum.DRAFT_EXPIRED.toException();
            case ACTIVE -> { }
        }

        if (draft.getAmount() != null && draft.getAmount().compareTo(requestedAmount) != 0) {
            throw TransferErrorEnum.DRAFT_AMOUNT_MISMATCH.toException(Map.of(
                    TransferErrorDetailKeyEnum.EXPECTED_AMOUNT.getKey(), draft.getAmount(),
                    TransferErrorDetailKeyEnum.REQUESTED_AMOUNT.getKey(), requestedAmount
            ));
        }
        if (draft.getSourceAccountId() != null && !draft.getSourceAccountId().equals(requestedSourceAccountId)) {
            throw TransferErrorEnum.DRAFT_SOURCE_ACCOUNT_MISMATCH.toException();
        }
        return draft;
    }

    private Account lockOwnedSourceAccount(String sourceAccountId, String userId) {
        Account account = accountRepository.findByIdAndUserIdForUpdate(sourceAccountId, userId)
                .orElseThrow(() -> accountRepository.findById(sourceAccountId).isPresent()
                        ? TransferErrorEnum.SOURCE_ACCOUNT_FORBIDDEN.toException()
                        : TransferErrorEnum.SOURCE_ACCOUNT_NOT_FOUND.toException());
        if (!AccountStatusEnum.ACTIVE.name().equals(account.getStatus())) {
            throw TransferErrorEnum.SOURCE_ACCOUNT_INACTIVE.toException();
        }
        return account;
    }

    private TransferMethod validateMethodAndLimits(
            String methodCode,
            boolean isHomeBank,
            BigDecimal transferAmount
    ) {
        if (TransferMethodCodeEnum.INTERNAL.name().equals(methodCode) && !isHomeBank) {
            throw TransferErrorEnum.INTERNAL_METHOD_HOME_BANK_ONLY.toException();
        }
        TransferMethod method = transferMethodRepository
                .findByMethodCodeAndIsActive(methodCode, TransferFlagEnum.ACTIVE.getValue())
                .orElseThrow(() -> TransferErrorEnum.UNSUPPORTED_TRANSFER_METHOD.toExceptionWithSuffix(methodCode));

        if (method.getMinAmount() != null && transferAmount.compareTo(method.getMinAmount()) < 0) {
            throw TransferErrorEnum.AMOUNT_BELOW_METHOD_MIN.toException(Map.of(
                    TransferErrorDetailKeyEnum.MIN_AMOUNT.getKey(), method.getMinAmount(),
                    TransferErrorDetailKeyEnum.REQUESTED_AMOUNT.getKey(), transferAmount
            ));
        }
        if (method.getMaxAmount() != null && transferAmount.compareTo(method.getMaxAmount()) > 0) {
            throw TransferErrorEnum.AMOUNT_ABOVE_METHOD_MAX.toException(Map.of(
                    TransferErrorDetailKeyEnum.MAX_AMOUNT.getKey(), method.getMaxAmount(),
                    TransferErrorDetailKeyEnum.REQUESTED_AMOUNT.getKey(), transferAmount
            ));
        }
        return method;
    }

    private void ensureWithinDailyTransferLimit(
            Account sourceAccount,
            BigDecimal transferAmount,
            OffsetDateTime executedAt
    ) {
        BigDecimal dailyLimit = sourceAccount.getDailyTransferLimit();
        if (dailyLimit == null) {
            return;
        }
        OffsetDateTime dayStart = executedAt.atZoneSameInstant(WibTimeUtil.WIB_ZONE)
                .toLocalDate()
                .atStartOfDay(WibTimeUtil.WIB_ZONE)
                .toOffsetDateTime();
        BigDecimal usedToday = transferRepository.sumSuccessfulAmountBySourceAccountAndPeriod(
                sourceAccount.getId(),
                TransferStatusEnum.SUCCESS.name(),
                dayStart,
                dayStart.plusDays(1)
        );
        BigDecimal safeUsedToday = usedToday != null ? usedToday : BigDecimal.ZERO;
        if (safeUsedToday.add(transferAmount).compareTo(dailyLimit) > 0) {
            throw TransferErrorEnum.DAILY_LIMIT_EXCEEDED.toException(Map.of(
                    TransferErrorDetailKeyEnum.DAILY_LIMIT.getKey(), dailyLimit,
                    TransferErrorDetailKeyEnum.USED_TODAY.getKey(), safeUsedToday,
                    TransferErrorDetailKeyEnum.REQUESTED_AMOUNT.getKey(), transferAmount
            ));
        }
    }

    private void ensureSufficientBalance(BigDecimal availableBalance, BigDecimal totalDebitAmount) {
        if (availableBalance.compareTo(totalDebitAmount) < 0) {
            throw TransferErrorEnum.INSUFFICIENT_BALANCE.toException(Map.of(
                    TransferErrorDetailKeyEnum.REQUIRED_AMOUNT.getKey(), totalDebitAmount,
                    TransferErrorDetailKeyEnum.AVAILABLE_BALANCE.getKey(), availableBalance
            ));
        }
    }

    private Transfer persistTransferRecord(
            String userId,
            String draftId,
            String sourceAccountId,
            String methodCode,
            TransferExecuteRequest executeRequest,
            BigDecimal adminFee,
            String idempotencyKey,
            OffsetDateTime pinVerifiedAt,
            OffsetDateTime executedAt
    ) {
        String transferId = TransferIdPrefixEnum.TRANSFER.getPrefix() + CryptoHashUtil.newUuid().substring(0, 12);
        String refId = CryptoHashUtil.generateTransactionRefId();
        String trimmedNote = executeRequest.note() != null ? executeRequest.note().trim() : null;

        Transfer transfer = Transfer.builder()
                .id(transferId)
                .refId(refId)
                .userId(userId)
                .draftId(draftId)
                .sourceAccountId(sourceAccountId)
                .methodCode(methodCode)
                .amount(executeRequest.amount())
                .feeAmount(adminFee)
                .currency(CurrencyCodeEnum.IDR.name())
                .purposeCode(TransferPurposeEnum.resolveCodeOrDefault(executeRequest.purposeCode()))
                .categoryCode(LedgerCategoryCodeEnum.OUTGOING_TRANSFER.name())
                .note(trimmedNote != null && !trimmedNote.isEmpty() ? trimmedNote : null)
                .status(TransferStatusEnum.SUCCESS.name())
                .switchRef(TransferIdPrefixEnum.SWITCH_REF.getPrefix() + refId)
                .idempotencyKey(idempotencyKey)
                .pinVerifiedAt(pinVerifiedAt)
                .createdAt(executedAt)
                .updatedAt(executedAt)
                .build();

        try {
            return transferRepository.saveAndFlush(transfer);
        } catch (DataIntegrityViolationException ex) {
            throw TransferErrorEnum.DUPLICATE_TRANSFER.toException();
        }
    }
}
