package id.bni.nara.module.assistant.mapper;

import id.bni.nara.common.util.AccountMaskingUtil;
import id.bni.nara.common.util.CategoryMetaCatalog;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.accounts.mapper.AccountMapper;
import id.bni.nara.module.accounts.model.dto.response.AccountItemDto;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.model.entity.EwalletAccount;
import id.bni.nara.module.assistant.model.constants.AssistantIdPrefixEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantReplyMessageEnum;
import id.bni.nara.module.assistant.model.constants.EwalletTopupStatusEnum;
import id.bni.nara.module.assistant.model.dto.internal.ActiveDraft;
import id.bni.nara.module.assistant.model.dto.internal.MutationQueryFilter;
import id.bni.nara.module.assistant.model.dto.internal.PendingSuggestion;
import id.bni.nara.module.assistant.model.dto.internal.SuggestedRecipient;
import id.bni.nara.module.assistant.model.dto.response.AssistantDisambiguationPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantInsufficientBalancePayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantMutationQueryPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantNotFoundPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantQuestProgressPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantRecipientCandidateDto;
import id.bni.nara.module.assistant.model.dto.response.AssistantSpendingAnomalyPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantTopupBillMultiPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantTopupBillOptionDto;
import id.bni.nara.module.assistant.model.dto.response.AssistantTopupBillPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantTransferPayload;
import id.bni.nara.module.assistant.model.dto.response.PendingTargetDto;
import id.bni.nara.module.assistant.model.dto.response.SpendingAnomalyItemDto;
import id.bni.nara.module.assistant.model.entity.AssistantIntentLog;
import id.bni.nara.module.assistant.model.entity.EwalletTopup;
import id.bni.nara.module.assistant.model.entity.EwalletTopupDraft;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedMutationCriteria;
import id.bni.nara.module.assistant.repository.projection.EwalletDraftStateProjection;
import id.bni.nara.module.assistant.repository.projection.EwalletTopupReceiptProjection;
import id.bni.nara.module.assistant.repository.projection.LatestSessionIntentProjection;
import id.bni.nara.module.gamification.model.dto.response.QuestItemDto;
import id.bni.nara.module.insights.model.dto.response.CategoryTransactionItemDto;
import id.bni.nara.module.transactions.model.constants.LedgerCategoryCodeEnum;
import id.bni.nara.module.transactions.model.constants.LedgerEntryCodeEnum;
import id.bni.nara.module.transactions.model.constants.LedgerEntryStatusEnum;
import id.bni.nara.module.transactions.model.constants.LedgerEntryTypeEnum;
import id.bni.nara.module.transactions.model.constants.TransactionDirectionEnum;
import id.bni.nara.module.transactions.model.constants.TransactionMethodLabelEnum;
import id.bni.nara.module.transactions.model.entity.AccountLedgerEntry;
import id.bni.nara.module.transactions.repository.projection.MutationTransactionProjection;
import id.bni.nara.module.transfers.model.dto.response.ReceiptRecipientDto;
import id.bni.nara.module.transfers.model.dto.response.ReceiptSourceAccountDto;
import id.bni.nara.module.transfers.model.dto.response.TransferInquiryDataDto;
import id.bni.nara.module.transfers.model.dto.response.TransferReceiptDataDto;
import id.bni.nara.module.transfers.repository.projection.ActiveSessionDraftProjection;
import id.bni.nara.module.transfers.repository.projection.RecipientWithBankProjection;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

@Component
@RequiredArgsConstructor
public class AssistantMapper {

    private static final String OPTION_CATEGORY_EWALLET = "EWALLET";
    private static final String RECEIPT_EWALLET_BANK = "E-WALLET";
    private static final int SQL_FLAG_DISABLED = 0;
    private static final int SQL_FLAG_ENABLED = 1;
    private static final String EMPTY_FILTER_VALUE = "";

    private final AccountMapper accountMapper;

    public AssistantRecipientCandidateDto toRecipientCandidateDto(RecipientWithBankProjection recipient) {
        String holder = recipient.getAccountHolderName();
        String accountNumber = recipient.getAccountNumber();
        String displayAlias = recipient.getAliasName() != null ? recipient.getAliasName() : holder;
        return new AssistantRecipientCandidateDto(
                recipient.getId(),
                displayAlias,
                holder,
                recipient.getBankCode(),
                recipient.getBankName(),
                accountNumber,
                AccountMaskingUtil.last4Digits(accountNumber),
                AccountMaskingUtil.extractInitials(holder)
        );
    }

    public AssistantDisambiguationPayload toDisambiguationPayload(
            String queryName,
            Long amount,
            List<RecipientWithBankProjection> matches
    ) {
        List<AssistantRecipientCandidateDto> candidates = matches.stream()
                .map(this::toRecipientCandidateDto)
                .toList();
        return new AssistantDisambiguationPayload(
                AssistantIntentTypeEnum.DISAMBIGUATION.name(),
                queryName,
                amount,
                candidates
        );
    }

    public AssistantTopupBillOptionDto toEwalletOptionDto(EwalletAccount wallet, BigDecimal adminFee) {
        String label = wallet.getProviderName()
                + (wallet.getLabelHint() != null ? " " + wallet.getLabelHint() : "")
                + " (" + wallet.getPhoneNumber() + ")";
        long feeValue = adminFee != null ? adminFee.longValue() : 0L;
        return new AssistantTopupBillOptionDto(
                wallet.getId(),
                OPTION_CATEGORY_EWALLET,
                wallet.getProviderCode(),
                wallet.getProviderName(),
                wallet.getPhoneNumber(),
                label,
                null,
                feeValue
        );
    }

    public AssistantTopupBillMultiPayload toTopupBillMultiPayload(
            String categoryLabel,
            Long amount,
            List<AssistantTopupBillOptionDto> options
    ) {
        return new AssistantTopupBillMultiPayload(
                AssistantIntentTypeEnum.TOPUP_BILL_MULTI.name(),
                categoryLabel,
                amount,
                options
        );
    }

    public AssistantTopupBillPayload toTopupBillPayload(
            EwalletAccount targetWallet,
            BigDecimal adminFee,
            Long amount,
            Account sourceAccount,
            String inquiryToken
    ) {
        return new AssistantTopupBillPayload(
                AssistantIntentTypeEnum.TOPUP_BILL_INTENT.name(),
                toEwalletOptionDto(targetWallet, adminFee),
                amount,
                toAccountItemDto(sourceAccount),
                inquiryToken
        );
    }

    public EwalletTopupDraft toEwalletTopupDraft(
            String draftId,
            String tokenHash,
            String userId,
            String intentId,
            EwalletAccount targetWallet,
            Account sourceAccount,
            BigDecimal requestedAmount,
            BigDecimal adminFee,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt
    ) {
        return EwalletTopupDraft.builder()
                .id(draftId)
                .tokenHash(tokenHash)
                .userId(userId)
                .intentId(intentId)
                .ewalletAccountId(targetWallet.getId())
                .sourceAccountId(sourceAccount.getId())
                .amount(requestedAmount)
                .feeAmount(adminFee)
                .expiresAt(expiresAt)
                .createdAt(createdAt)
                .build();
    }

    public EwalletTopup toEwalletTopup(
            String topupId,
            String refId,
            String userId,
            EwalletDraftStateProjection draft,
            EwalletAccount targetWallet,
            Account sourceAccount,
            BigDecimal requestedAmount,
            BigDecimal feeAmount,
            String normalizedIdempotencyKey,
            OffsetDateTime pinVerifiedAt,
            OffsetDateTime executedAt
    ) {
        return EwalletTopup.builder()
                .id(topupId)
                .refId(refId)
                .userId(userId)
                .draftId(draft.getId())
                .ewalletAccountId(targetWallet.getId())
                .sourceAccountId(sourceAccount.getId())
                .intentId(draft.getIntentId())
                .amount(requestedAmount)
                .feeAmount(feeAmount)
                .status(EwalletTopupStatusEnum.SUCCESS.name())
                .idempotencyKey(normalizedIdempotencyKey)
                .pinVerifiedAt(pinVerifiedAt)
                .createdAt(executedAt)
                .updatedAt(executedAt)
                .build();
    }

    public AssistantTransferPayload toTransferPayload(
            TransferInquiryDataDto inquiry,
            Account sourceAccount,
            long amount,
            long adminFee,
            boolean isExtreme,
            String extremeWarning
    ) {
        return new AssistantTransferPayload(
                AssistantIntentTypeEnum.TRANSFER_INTENT.name(),
                inquiry,
                toAccountItemDto(sourceAccount),
                amount,
                adminFee,
                isExtreme,
                extremeWarning
        );
    }

    public AccountLedgerEntry toTopupLedgerDebitEntry(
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
        return AccountLedgerEntry.builder()
                .accountId(accountId)
                .ewalletTopupId(ewalletTopupId)
                .entryType(LedgerEntryTypeEnum.DEBIT.name())
                .entryCode(entryCode.name())
                .categoryCode(categoryCode.name())
                .merchantName(merchantName)
                .description(description)
                .amount(amount)
                .balanceAfter(balanceAfter)
                .status(LedgerEntryStatusEnum.SUCCESS.name())
                .createdAt(createdAt)
                .build();
    }

    public AssistantIntentLog toAssistantIntentLog(
            String userId,
            String intentId,
            String parentIntentId,
            String sessionId,
            String inputChannel,
            String detectedAction,
            String outcomeCode,
            String extractedAlias,
            Long extractedAmount,
            String candidatesJson,
            String redactedMessage,
            String modelVersion,
            String routingTier,
            long latencyMs,
            OffsetDateTime createdAt
    ) {
        return AssistantIntentLog.builder()
                .id(intentId)
                .userId(userId)
                .parentIntentId(parentIntentId)
                .sessionId(sessionId)
                .inputChannel(inputChannel)
                .detectedAction(detectedAction)
                .outcomeCode(outcomeCode)
                .extractedAlias(extractedAlias)
                .extractedAmount(extractedAmount != null ? BigDecimal.valueOf(extractedAmount) : null)
                .candidatesJson(candidatesJson)
                .messageRedacted(redactedMessage)
                .nluModelVersion(modelVersion)
                .routingTier(routingTier)
                .latencyMs(latencyMs)
                .createdAt(createdAt)
                .build();
    }

    public AssistantInsufficientBalancePayload toInsufficientBalancePayload(
            long requiredAmount,
            long availableBalance,
            Account currentSource,
            List<Account> alternativeAccounts,
            PendingTargetDto pendingTarget
    ) {
        List<AccountItemDto> alternatives = alternativeAccounts.stream()
                .map(accountMapper::toAccountItemDto)
                .toList();
        return new AssistantInsufficientBalancePayload(
                AssistantIntentTypeEnum.INSUFFICIENT_BALANCE.name(),
                requiredAmount,
                availableBalance,
                accountMapper.toAccountItemDto(currentSource),
                alternatives,
                pendingTarget
        );
    }

    public AccountItemDto toAccountItemDto(Account account) {
        return accountMapper.toAccountItemDto(account);
    }

    public TransferReceiptDataDto toTransferReceiptDataDto(EwalletTopupReceiptProjection row) {
        OffsetDateTime executedAt = row.getCreatedAt() != null ? row.getCreatedAt() : WibTimeUtil.nowWib();
        return new TransferReceiptDataDto(
                row.getRefId(),
                EwalletTopupStatusEnum.SUCCESS.name(),
                WibTimeUtil.toIsoWib(executedAt),
                WibTimeUtil.formatReceiptTimestamp(executedAt),
                normalizeAmount(row.getAmount()),
                normalizeAmount(row.getFeeAmount()),
                normalizeAmount(row.getTotalAmount()),
                new ReceiptRecipientDto(row.getProviderName(), RECEIPT_EWALLET_BANK, row.getPhoneNumber(), true),
                new ReceiptSourceAccountDto(
                        row.getProductName(),
                        AccountMaskingUtil.maskAccountNumber(row.getAccountNumber()),
                        normalizeAmount(row.getEffectiveBalance())
                )
        );
    }

    public TransferReceiptDataDto toTransferReceiptDataDto(
            String refId,
            OffsetDateTime executedAt,
            BigDecimal amount,
            BigDecimal feeAmount,
            BigDecimal totalAmount,
            EwalletAccount wallet,
            Account sourceAccount,
            BigDecimal remainingBalance
    ) {
        return new TransferReceiptDataDto(
                refId,
                EwalletTopupStatusEnum.SUCCESS.name(),
                WibTimeUtil.toIsoWib(executedAt),
                WibTimeUtil.formatReceiptTimestamp(executedAt),
                normalizeAmount(amount),
                normalizeAmount(feeAmount),
                normalizeAmount(totalAmount),
                new ReceiptRecipientDto(wallet.getProviderName(), RECEIPT_EWALLET_BANK, wallet.getPhoneNumber(), true),
                new ReceiptSourceAccountDto(
                        sourceAccount.getProductName(),
                        AccountMaskingUtil.maskAccountNumber(sourceAccount.getAccountNumber()),
                        normalizeAmount(remainingBalance)
                )
        );
    }

    public MutationQueryFilter toMutationQueryFilter(String userId, ParsedMutationCriteria criteria) {
        String entryType = criteria.isIncomeQuery()
                ? LedgerEntryTypeEnum.CREDIT.name()
                : LedgerEntryTypeEnum.DEBIT.name();
        boolean useDateRange = criteria.hasDateRange();
        OffsetDateTime fallbackTimestamp = WibTimeUtil.nowWib();
        boolean hasEndExclusive = useDateRange && criteria.endExclusive() != null;
        boolean hasCategory = criteria.categoryCode() != null && !criteria.categoryCode().isBlank();
        boolean hasKeyword = criteria.keywordFilter() != null && !criteria.keywordFilter().isBlank();

        String keywordPattern = hasKeyword
                ? "%" + criteria.keywordFilter().toUpperCase(Locale.ROOT) + "%"
                : EMPTY_FILTER_VALUE;

        return new MutationQueryFilter(
                userId,
                entryType,
                useDateRange ? SQL_FLAG_ENABLED : SQL_FLAG_DISABLED,
                criteria.period() != null ? criteria.period() : EMPTY_FILTER_VALUE,
                useDateRange ? criteria.startInclusive() : fallbackTimestamp,
                hasEndExclusive ? SQL_FLAG_ENABLED : SQL_FLAG_DISABLED,
                hasEndExclusive ? criteria.endExclusive() : fallbackTimestamp,
                hasCategory ? SQL_FLAG_ENABLED : SQL_FLAG_DISABLED,
                hasCategory ? criteria.categoryCode() : EMPTY_FILTER_VALUE,
                hasKeyword ? SQL_FLAG_ENABLED : SQL_FLAG_DISABLED,
                keywordPattern
        );
    }

    public CategoryTransactionItemDto toCategoryTransactionItemDto(MutationTransactionProjection transaction) {
        OffsetDateTime createdAt = transaction.getCreatedAtUtc() != null
                ? transaction.getCreatedAtUtc().atOffset(ZoneOffset.UTC)
                : WibTimeUtil.nowWib();
        CategoryMetaCatalog.CategoryMeta categoryMetadata = CategoryMetaCatalog.get(transaction.getCategoryCode());
        String description = transaction.getDescription();
        String merchantName = transaction.getMerchantName();
        long transactionAmount = transaction.getAmount() != null ? transaction.getAmount().longValue() : 0L;
        return new CategoryTransactionItemDto(
                AssistantIdPrefixEnum.LEDGER_TX.getPrefix() + transaction.getLedgerEntryId(),
                transaction.getAccountId(),
                transaction.getPeriodYm(),
                WibTimeUtil.toIsoWib(createdAt),
                WibTimeUtil.formatShortDate(createdAt),
                TransactionDirectionEnum.fromEntryType(transaction.getEntryType()).name(),
                categoryMetadata.code(),
                categoryMetadata.name(),
                description != null
                        ? description
                        : AssistantReplyMessageEnum.ANALYTICS_FALLBACK_TRANSACTION_TITLE.getTemplate(),
                merchantName != null
                        ? merchantName
                        : AssistantReplyMessageEnum.ANALYTICS_FALLBACK_MERCHANT_SUBTITLE.getTemplate(),
                TransactionMethodLabelEnum.resolveLabel(transaction.getMethodCode()),
                transaction.getStatus(),
                transactionAmount
        );
    }

    public AssistantMutationQueryPayload toMutationQueryPayload(
            ParsedMutationCriteria criteria,
            long totalAmount,
            int transactionCount,
            List<CategoryTransactionItemDto> topTransactions
    ) {
        return new AssistantMutationQueryPayload(
                AssistantIntentTypeEnum.MUTATION_QUERY.name(),
                criteria.period(),
                criteria.periodLabel(),
                criteria.categoryCode(),
                criteria.categoryLabel(),
                totalAmount,
                transactionCount,
                topTransactions
        );
    }

    public SpendingAnomalyItemDto toSpendingAnomalyItemDto(
            String categoryCode,
            long currentAmount,
            long baselineAmount,
            long spendIncreaseAmount,
            double increasePercentage,
            String period
    ) {
        CategoryMetaCatalog.CategoryMeta categoryMetadata = CategoryMetaCatalog.get(categoryCode);
        return new SpendingAnomalyItemDto(
                categoryCode,
                categoryMetadata.name(),
                categoryMetadata.iconKey(),
                categoryMetadata.color(),
                currentAmount,
                baselineAmount,
                spendIncreaseAmount,
                increasePercentage,
                period
        );
    }

    public AssistantSpendingAnomalyPayload toSpendingAnomalyPayload(
            String monthLabel,
            long totalCurrentSpend,
            long totalBaselineSpend,
            double overallIncreasePercentage,
            List<SpendingAnomalyItemDto> anomalies,
            List<QuestItemDto> suggestedQuests
    ) {
        return new AssistantSpendingAnomalyPayload(
                AssistantIntentTypeEnum.SPENDING_ANOMALY.name(),
                monthLabel,
                AssistantReplyMessageEnum.ANALYTICS_BASELINE_LABEL.getTemplate(),
                totalCurrentSpend,
                totalBaselineSpend,
                overallIncreasePercentage,
                anomalies,
                suggestedQuests
        );
    }

    public AssistantQuestProgressPayload toQuestProgressPayload(
            List<QuestItemDto> quests,
            int unlockedBadgeCount,
            int availableVoucherCount
    ) {
        return new AssistantQuestProgressPayload(
                AssistantIntentTypeEnum.QUEST_PROGRESS.name(),
                quests,
                unlockedBadgeCount,
                availableVoucherCount
        );
    }

    public PendingTargetDto toTransferPendingTargetDto(RecipientWithBankProjection recipient, long amount) {
        return new PendingTargetDto(
                LedgerEntryCodeEnum.TRANSFER.name(),
                recipient.getBankCode(),
                recipient.getAccountNumber(),
                amount
        );
    }

    public AssistantNotFoundPayload toNotFoundPayload(String queryName) {
        return new AssistantNotFoundPayload(AssistantIntentTypeEnum.NOT_FOUND.name(), queryName, null, null);
    }

    public ActiveDraft toActiveDraft(ActiveSessionDraftProjection row) {
        return new ActiveDraft(
                row.getId(),
                row.getIntentId(),
                row.getRecipientId(),
                row.getSourceAccountId(),
                row.getAmount() != null ? row.getAmount().longValue() : null,
                row.getDestAccountHolderName()
        );
    }

    public PendingSuggestion toPendingSuggestion(
            LatestSessionIntentProjection row,
            List<SuggestedRecipient> candidates
    ) {
        Long extractedAmount = row.getExtractedAmount() != null ? row.getExtractedAmount().longValue() : null;
        return new PendingSuggestion(
                row.getId(),
                row.getExtractedAlias(),
                extractedAmount,
                candidates
        );
    }

    private BigDecimal normalizeAmount(BigDecimal rawAmount) {
        if (rawAmount == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal stripped = rawAmount.stripTrailingZeros();
        return stripped.scale() <= 0 ? stripped.setScale(0, RoundingMode.UNNECESSARY) : stripped;
    }
}
