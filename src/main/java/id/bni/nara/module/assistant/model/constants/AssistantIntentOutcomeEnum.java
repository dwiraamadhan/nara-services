package id.bni.nara.module.assistant.model.constants;

/**
 * Specialized intent-log outcome codes recorded outside standard {@link AssistantIntentTypeEnum} names.
 */
public enum AssistantIntentOutcomeEnum {
    RECIPIENT_SUGGESTION,
    /** Recipient known, NARA asked for the amount. */
    TRANSFER_AWAITING_AMOUNT,
    /** Amount known, NARA asked for the recipient. */
    TRANSFER_AWAITING_RECIPIENT,
    /** E-wallet known (provider code in extracted_alias), NARA asked for the top-up amount. */
    TOPUP_AWAITING_AMOUNT,
    /** Parser and model disagreed, NARA asked which intent was meant ({@link RoutingChoiceEnum}). */
    ROUTING_CLARIFICATION
}
