package id.bni.nara.module.assistant.model.dto.internal;

/**
 * Candidate recipient saved inside a pending suggestion intent log for multi-turn confirmation.
 */
public record SuggestedRecipient(
        String id,
        String aliasName,
        String accountHolderName
) {

    public String displayName() {
        return aliasName != null && !aliasName.isBlank() ? aliasName : accountHolderName;
    }
}
