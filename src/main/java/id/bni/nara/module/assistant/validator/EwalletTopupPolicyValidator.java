package id.bni.nara.module.assistant.validator;

import id.bni.nara.common.config.FeeProperties;
import id.bni.nara.module.accounts.model.entity.EwalletProvider;
import id.bni.nara.module.assistant.model.constants.AssistantErrorDetailKeyEnum;
import id.bni.nara.module.assistant.model.constants.AssistantErrorEnum;
import id.bni.nara.module.assistant.model.constants.EwalletDraftStateEnum;
import id.bni.nara.module.assistant.model.dto.request.AssistantTopupBillExecuteRequest;
import id.bni.nara.module.assistant.repository.projection.EwalletDraftStateProjection;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Shared domain validation and fee resolution rules for e-wallet top-up drafts and settlements.
 */
@Component
@RequiredArgsConstructor
public class EwalletTopupPolicyValidator {

    private final FeeProperties feeProperties;

    public void validateProviderPolicy(String providerCode, EwalletProvider provider, BigDecimal requestedAmount) {
        if (provider == null) {
            return;
        }
        if (!provider.isActiveProvider()) {
            throw AssistantErrorEnum.EWALLET_PROVIDER_INACTIVE.toException(Map.of(
                    AssistantErrorDetailKeyEnum.PROVIDER_CODE.getKey(), providerCode
            ));
        }
        if (provider.getMinTopupAmount() != null && requestedAmount.compareTo(provider.getMinTopupAmount()) < 0) {
            throw AssistantErrorEnum.TOPUP_AMOUNT_BELOW_MIN.toException(Map.of(
                    AssistantErrorDetailKeyEnum.MIN_AMOUNT.getKey(), provider.getMinTopupAmount(),
                    AssistantErrorDetailKeyEnum.REQUESTED_AMOUNT.getKey(), requestedAmount
            ));
        }
        if (provider.getMaxTopupAmount() != null && requestedAmount.compareTo(provider.getMaxTopupAmount()) > 0) {
            throw AssistantErrorEnum.TOPUP_AMOUNT_ABOVE_MAX.toException(Map.of(
                    AssistantErrorDetailKeyEnum.MAX_AMOUNT.getKey(), provider.getMaxTopupAmount(),
                    AssistantErrorDetailKeyEnum.REQUESTED_AMOUNT.getKey(), requestedAmount
            ));
        }
    }

    public BigDecimal resolveEffectiveFee(EwalletProvider provider) {
        if (provider != null && provider.getAdminFee() != null
                && provider.getAdminFee().compareTo(BigDecimal.ZERO) > 0) {
            return provider.getAdminFee();
        }
        return BigDecimal.valueOf(feeProperties.ewalletTopup());
    }

    public BigDecimal resolveDraftFee(EwalletDraftStateProjection draft, EwalletProvider provider) {
        return draft.getFeeAmount() != null ? draft.getFeeAmount() : resolveEffectiveFee(provider);
    }

    public void validateDraftEligibility(
            String userId,
            AssistantTopupBillExecuteRequest executeRequest,
            BigDecimal requestedAmount,
            EwalletDraftStateProjection draft
    ) {
        if (!userId.equals(draft.getUserId())) {
            throw AssistantErrorEnum.TOPUP_TOKEN_FORBIDDEN.toException();
        }
        EwalletDraftStateEnum draftState = EwalletDraftStateEnum.fromCode(draft.getDraftState()).orElse(null);
        if (draftState == EwalletDraftStateEnum.USED) {
            throw AssistantErrorEnum.TOPUP_DRAFT_ALREADY_USED.toException();
        }
        if (draftState != EwalletDraftStateEnum.ACTIVE) {
            throw AssistantErrorEnum.TOPUP_DRAFT_EXPIRED.toException();
        }
        if (draft.getAmount() != null && draft.getAmount().compareTo(requestedAmount) != 0) {
            throw AssistantErrorEnum.TOPUP_DRAFT_AMOUNT_MISMATCH.toException(Map.of(
                    AssistantErrorDetailKeyEnum.EXPECTED_AMOUNT.getKey(), draft.getAmount(),
                    AssistantErrorDetailKeyEnum.REQUESTED_AMOUNT.getKey(), requestedAmount
            ));
        }
        if (draft.getSourceAccountId() != null
                && !draft.getSourceAccountId().equals(executeRequest.sourceAccountId().trim())) {
            throw AssistantErrorEnum.TOPUP_DRAFT_SOURCE_MISMATCH.toException();
        }
        if (draft.getEwalletAccountId() != null
                && !draft.getEwalletAccountId().equals(executeRequest.optionId().trim())) {
            throw AssistantErrorEnum.TOPUP_DRAFT_OPTION_MISMATCH.toException();
        }
    }

    public void ensureSufficientBalance(BigDecimal availableBalance, BigDecimal totalAmount) {
        if (availableBalance.compareTo(totalAmount) < 0) {
            throw AssistantErrorEnum.INSUFFICIENT_BALANCE_TOPUP.toException(Map.of(
                    AssistantErrorDetailKeyEnum.REQUIRED_AMOUNT.getKey(), totalAmount,
                    AssistantErrorDetailKeyEnum.AVAILABLE_BALANCE.getKey(), availableBalance
            ));
        }
    }
}
