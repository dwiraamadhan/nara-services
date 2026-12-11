package id.bni.nara.module.assistant.model.dto.internal;

/**
 * Snapshot of an active transfer draft within the current assistant chat session.
 */
public record ActiveDraft(
        String draftId,
        String intentId,
        String recipientId,
        String sourceAccountId,
        Long amount,
        String holderName
) {
}
