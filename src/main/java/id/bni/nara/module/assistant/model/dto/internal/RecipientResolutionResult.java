package id.bni.nara.module.assistant.model.dto.internal;

import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.transfers.repository.projection.RecipientWithBankProjection;

/**
 * Outcome of resolving a transfer recipient query: either a concrete recipient projection,
 * an early conversational response (fuzzy suggestion / disambiguation / not found), or unresolved.
 */
public record RecipientResolutionResult(
        RecipientWithBankProjection recipient,
        AssistantChatResponse earlyResponse
) {

    public static RecipientResolutionResult resolved(RecipientWithBankProjection recipient) {
        return new RecipientResolutionResult(recipient, null);
    }

    public static RecipientResolutionResult earlyResponse(AssistantChatResponse response) {
        return new RecipientResolutionResult(null, response);
    }

    public static RecipientResolutionResult unresolved() {
        return new RecipientResolutionResult(null, null);
    }

    public boolean hasEarlyResponse() {
        return earlyResponse != null;
    }
}
