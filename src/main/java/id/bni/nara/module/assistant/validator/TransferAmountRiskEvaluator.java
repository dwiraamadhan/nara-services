package id.bni.nara.module.assistant.validator;

import id.bni.nara.common.util.IdrFormatter;
import id.bni.nara.module.assistant.model.constants.AssistantPolicyEnum;
import id.bni.nara.module.assistant.model.constants.AssistantReplyMessageEnum;
import id.bni.nara.module.transactions.model.constants.LedgerCategoryCodeEnum;
import id.bni.nara.module.transactions.model.constants.LedgerEntryTypeEnum;
import id.bni.nara.module.transactions.repository.AccountLedgerEntryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/**
 * Evaluates whether an outgoing transfer amount exceeds the user's historical median
 * by the configured policy multiplier and returns a warning prompt if so.
 */
@Component
@RequiredArgsConstructor
public class TransferAmountRiskEvaluator {

    private final AccountLedgerEntryRepository accountLedgerEntryRepository;

    public Optional<String> evaluateExtremeTransferWarning(String userId, BigDecimal requestedAmount) {
        BigDecimal typicalTransfer = resolveMedianOutgoingTransfer(userId);
        long multiplier = AssistantPolicyEnum.EXTREME_TRANSFER_MULTIPLIER.getValue();
        BigDecimal threshold = typicalTransfer.multiply(BigDecimal.valueOf(multiplier));
        if (requestedAmount.compareTo(threshold) <= 0) {
            return Optional.empty();
        }
        long ratio = Math.max(
                multiplier,
                requestedAmount.divide(typicalTransfer, 0, RoundingMode.HALF_UP).longValue()
        );
        return Optional.of(AssistantReplyMessageEnum.TRANSFER_EXTREME_AMOUNT_WARNING.format(
                ratio, IdrFormatter.formatIdr(typicalTransfer.longValue())
        ));
    }

    private BigDecimal resolveMedianOutgoingTransfer(String userId) {
        BigDecimal medianAmount = accountLedgerEntryRepository.findMedianOutgoingTransferAmount(
                userId, LedgerCategoryCodeEnum.OUTGOING_TRANSFER.name(), LedgerEntryTypeEnum.DEBIT.name()
        );
        if (medianAmount != null && medianAmount.compareTo(BigDecimal.ZERO) > 0) {
            return medianAmount;
        }
        return BigDecimal.valueOf(AssistantPolicyEnum.DEFAULT_TYPICAL_TRANSFER.getValue());
    }
}
