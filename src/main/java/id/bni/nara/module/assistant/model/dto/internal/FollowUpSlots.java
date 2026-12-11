package id.bni.nara.module.assistant.model.dto.internal;

import id.bni.nara.module.accounts.model.entity.Account;

/**
 * Slots extracted from a follow-up message revising an active transfer draft.
 */
public record FollowUpSlots(
        Long amount,
        String recipientQuery,
        Account sourceAccount,
        String amountNote
) {

    public FollowUpSlots(Long amount, String recipientQuery, Account sourceAccount) {
        this(amount, recipientQuery, sourceAccount, null);
    }

    public static FollowUpSlots empty() {
        return new FollowUpSlots(null, null, null);
    }

    public FollowUpSlots withRelativeAmount(RelativeAmount relativeAmount) {
        return new FollowUpSlots(relativeAmount.amount(), recipientQuery, sourceAccount, relativeAmount.note());
    }

    public boolean isEmpty() {
        return amount == null && recipientQuery == null && sourceAccount == null;
    }
}
