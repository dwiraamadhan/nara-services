package id.bni.nara.module.assistant.model.dto.internal;

import java.util.List;

/**
 * Recipient disambiguation suggestion awaiting user confirmation in the current session.
 */
public record PendingSuggestion(
        String intentId,
        String queryName,
        Long amount,
        List<SuggestedRecipient> candidates
) {
}
