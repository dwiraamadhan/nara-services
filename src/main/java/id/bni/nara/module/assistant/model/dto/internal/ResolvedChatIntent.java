package id.bni.nara.module.assistant.model.dto.internal;

import id.bni.nara.module.assistant.model.constants.AssistantIntentOutcomeEnum;
import id.bni.nara.module.assistant.model.dto.request.AssistantChatRequest;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedAction;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedMutationCriteria;

/**
 * Immutable output contract emitted by {@code AssistantIntentResolver} for execution and logging.
 */
public record ResolvedChatIntent(
        String userId,
        AssistantChatRequest rawRequest,
        AssistantChatRequest effectiveRequest,
        String message,
        String routingTier,
        String modelVersion,
        ParsedAction resolvedAction,
        Long resolvedAmount,
        String recipientAlias,
        String ewalletProvider,
        String ewalletHint,
        ParsedMutationCriteria mutationCriteria,
        boolean outOfScopeDetected,
        ActiveDraft followUpDraft,
        FollowUpSlots followUpSlots,
        AssistantChatResponse confirmationResponse,
        boolean confirmationIsSuggestion
) {

    public String parentIntentId() {
        return followUpDraft != null ? followUpDraft.intentId() : null;
    }

    public String resolveOutcome(AssistantChatResponse response) {
        return confirmationIsSuggestion
                ? AssistantIntentOutcomeEnum.RECIPIENT_SUGGESTION.name()
                : response.intentType();
    }
}
