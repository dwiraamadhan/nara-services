package id.bni.nara.module.assistant.model.dto.internal;

import id.bni.nara.module.assistant.model.constants.AssistantIntentOutcomeEnum;

/**
 * A transfer NARA asked to complete in this session: the recipient is known and the amount is
 * missing, or the other way round. Read from the latest intent log (no extra table).
 */
public record PendingTransferSlot(
        AssistantIntentOutcomeEnum awaiting,
        String recipientAlias,
        Long amount
) {
}
