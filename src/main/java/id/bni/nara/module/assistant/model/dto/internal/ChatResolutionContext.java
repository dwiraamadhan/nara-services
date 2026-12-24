package id.bni.nara.module.assistant.model.dto.internal;

import id.bni.nara.module.assistant.ai.ExtractedNluIntent;
import id.bni.nara.module.assistant.model.constants.AssistantIntentOutcomeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantModelVersionEnum;
import id.bni.nara.module.assistant.model.constants.AssistantRoutingTierEnum;
import id.bni.nara.module.assistant.model.dto.request.AssistantChatRequest;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedAction;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedMutationCriteria;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.Tier0Result;
import lombok.Getter;

import java.util.Optional;

/**
 * Stateful pipeline context holding intent resolution outputs across NLU tiers and follow-up stages.
 */
@Getter
public class ChatResolutionContext {

    private final String userId;
    private final AssistantChatRequest rawRequest;
    private final String message;
    private final boolean singleWord;
    private String routingTier;
    private String modelVersion;
    private ParsedAction resolvedAction;
    private Long resolvedAmount;
    private String recipientAlias;
    private String ewalletProvider;
    private String ewalletHint;
    private ParsedMutationCriteria mutationCriteria;
    private boolean outOfScopeDetected;
    private ActiveDraft followUpDraft;
    private FollowUpSlots followUpSlots;
    private AssistantChatRequest effectiveRequest;
    private AssistantChatResponse confirmationResponse;
    /** Log outcome when it differs from the reply's intent type; null otherwise. */
    private AssistantIntentOutcomeEnum confirmationOutcome;
    private boolean confirmationHandled;
    /** Intent the model read instead of Tier-0's, when the user should be asked which one is right. */
    private ParsedAction routingAlternative;

    private String cachedLlmProviderId;
    private Optional<ExtractedNluIntent> cachedLlmIntent;

    public ChatResolutionContext(String userId, AssistantChatRequest rawRequest) {
        this.userId = userId;
        this.rawRequest = rawRequest;
        this.message = rawRequest.message().trim();
        this.singleWord = this.message.split("\\s+").length < 2;
        this.routingTier = AssistantRoutingTierEnum.TIER_0_GATEWAY.name();
        this.modelVersion = AssistantModelVersionEnum.TIER0_REGEX.getVersion();
        this.resolvedAction = ParsedAction.UNKNOWN;
        this.effectiveRequest = rawRequest;
    }

    public void applyGuardrailRejection() {
        this.routingTier = AssistantRoutingTierEnum.TIER_0_GATEWAY.name();
        this.modelVersion = AssistantModelVersionEnum.GUARDRAIL_PRE.getVersion();
        this.outOfScopeDetected = true;
    }

    public void applyEdgeReply(AssistantEdgeReply edge) {
        this.modelVersion = AssistantModelVersionEnum.TIER0_EDGE.getVersion();
        this.resolvedAction = edge.action();
        this.confirmationResponse = edge.response();
    }

    public void applyPendingTransferSlot(String alias, Long amount) {
        this.resolvedAction = ParsedAction.TRANSFER;
        this.recipientAlias = alias;
        this.resolvedAmount = amount;
        this.modelVersion = AssistantModelVersionEnum.TIER0_CONTEXT.getVersion();
    }

    public void applyPendingTopupSlot(String providerCode, Long amount) {
        this.resolvedAction = ParsedAction.TOPUP_EWALLET;
        this.ewalletProvider = providerCode;
        this.resolvedAmount = amount;
        this.modelVersion = AssistantModelVersionEnum.TIER0_CONTEXT.getVersion();
    }

    public void applyMutationFollowUp(ParsedMutationCriteria criteria) {
        this.resolvedAction = ParsedAction.MUTATION_QUERY;
        this.mutationCriteria = criteria;
        this.modelVersion = AssistantModelVersionEnum.TIER0_CONTEXT.getVersion();
    }

    public void applyMenuShortcut(AssistantChatResponse response) {
        this.routingTier = AssistantRoutingTierEnum.TIER_0_GATEWAY.name();
        this.resolvedAction = ParsedAction.NAVIGATE;
        this.confirmationResponse = response;
    }

    public void applyTier0(Tier0Result tier0) {
        this.resolvedAction = tier0.action();
        this.resolvedAmount = tier0.amount();
        this.recipientAlias = tier0.recipientAlias();
        this.ewalletProvider = tier0.ewalletProvider();
        this.ewalletHint = tier0.ewalletHint();
        this.mutationCriteria = tier0.mutationCriteria();
    }

    /** The user picked an intent for their earlier message, whose slots were re-read for it. */
    public void applyRoutingChoice(Tier0Result slots, String resolvedAlias) {
        applyTier0(slots);
        this.recipientAlias = resolvedAlias;
        this.modelVersion = AssistantModelVersionEnum.TIER0_CONTEXT.getVersion();
    }

    public void proposeRoutingAlternative(ParsedAction alternative) {
        this.routingAlternative = alternative;
    }

    public void applyRoutingClarification(AssistantChatResponse question) {
        this.routingTier = AssistantRoutingTierEnum.TIER_1_SLM.name();
        this.modelVersion = AssistantModelVersionEnum.ONNX_BERT.getVersion();
        this.confirmationHandled = true;
        this.confirmationOutcome = AssistantIntentOutcomeEnum.ROUTING_CLARIFICATION;
        this.confirmationResponse = question;
    }

    public void applyOnnxOutOfScope() {
        this.routingTier = AssistantRoutingTierEnum.TIER_1_SLM.name();
        this.modelVersion = AssistantModelVersionEnum.ONNX_BERT.getVersion();
        this.outOfScopeDetected = true;
    }

    public void applyOnnxEnforceOverride(ParsedAction action, Tier0Result reread, String resolvedAlias) {
        this.routingTier = AssistantRoutingTierEnum.TIER_1_SLM.name();
        this.modelVersion = AssistantModelVersionEnum.ONNX_BERT.getVersion();
        this.resolvedAction = action;
        this.resolvedAmount = reread.amount();
        this.recipientAlias = resolvedAlias;
        this.ewalletProvider = reread.ewalletProvider();
        this.ewalletHint = reread.ewalletHint();
        this.mutationCriteria = reread.mutationCriteria();
    }

    public void applySelectedSuggestion(
            AssistantChatRequest updatedRequest,
            Long amount,
            String displayName,
            ActiveDraft activeDraft
    ) {
        this.confirmationHandled = true;
        this.effectiveRequest = updatedRequest;
        this.resolvedAction = ParsedAction.TRANSFER;
        this.resolvedAmount = amount;
        this.recipientAlias = displayName;
        this.modelVersion = AssistantModelVersionEnum.TIER0_CONTEXT.getVersion();
        if (activeDraft != null) {
            this.followUpDraft = activeDraft;
            this.followUpSlots = new FollowUpSlots(amount, null, null);
        }
    }

    public void applyConfirmationClarification(AssistantChatResponse response) {
        this.confirmationHandled = true;
        this.resolvedAction = ParsedAction.TRANSFER;
        this.modelVersion = AssistantModelVersionEnum.TIER0_CONTEXT.getVersion();
        this.confirmationResponse = response;
    }

    public void applyConfirmationDisambiguation(Long amount, String queryName, AssistantChatResponse response) {
        this.confirmationHandled = true;
        this.confirmationOutcome = AssistantIntentOutcomeEnum.RECIPIENT_SUGGESTION;
        this.resolvedAction = ParsedAction.TRANSFER;
        this.resolvedAmount = amount;
        this.recipientAlias = queryName;
        this.modelVersion = AssistantModelVersionEnum.TIER0_CONTEXT.getVersion();
        this.confirmationResponse = response;
    }

    public void applyActiveDraftRevision(
            ActiveDraft draft,
            FollowUpSlots slots
    ) {
        this.followUpDraft = draft;
        this.followUpSlots = slots;
        this.resolvedAction = ParsedAction.TRANSFER;
        this.modelVersion = AssistantModelVersionEnum.TIER0_CONTEXT.getVersion();
        this.resolvedAmount = slots.amount() != null ? slots.amount() : draft.amount();
        this.recipientAlias = slots.recipientQuery() != null ? slots.recipientQuery() : draft.holderName();
    }

    public void applyLlmOutOfScope(String providerId) {
        this.routingTier = resolveProviderTier(providerId);
        this.modelVersion = providerId;
        this.outOfScopeDetected = true;
    }

    public void applyLlmIntent(
            String providerId,
            ParsedAction action,
            ExtractedNluIntent nlu,
            String resolvedAlias,
            ParsedMutationCriteria resolvedCriteria
    ) {
        this.routingTier = resolveProviderTier(providerId);
        this.modelVersion = providerId;
        this.resolvedAction = action;
        if (this.resolvedAmount == null && nlu.amount() != null && nlu.amount() > 0) {
            this.resolvedAmount = nlu.amount();
        }
        this.recipientAlias = resolvedAlias;
        if (this.ewalletProvider == null) {
            this.ewalletProvider = nlu.ewalletProvider();
        }
        if (this.ewalletHint == null) {
            this.ewalletHint = nlu.ewalletHint();
        }
        if (resolvedCriteria != null) {
            this.mutationCriteria = resolvedCriteria;
        }
    }

    public boolean hasCachedLlmIntent() {
        return this.cachedLlmIntent != null;
    }

    public void cacheLlmResult(String providerId, Optional<ExtractedNluIntent> intent) {
        this.cachedLlmProviderId = providerId;
        this.cachedLlmIntent = intent;
    }

    public boolean hasSelectedOption() {
        return rawRequest.selectedOptionId() != null && !rawRequest.selectedOptionId().isBlank();
    }

    public boolean isFullTransferCommand() {
        return resolvedAction == ParsedAction.TRANSFER && recipientAlias != null && resolvedAmount != null;
    }

    public boolean canAttemptPendingSuggestion() {
        return !outOfScopeDetected && (resolvedAction == ParsedAction.UNKNOWN || hasSelectedOption());
    }

    public boolean canAttemptActiveDraftFollowUp() {
        return !outOfScopeDetected
                && !confirmationHandled
                && (resolvedAction == ParsedAction.UNKNOWN || resolvedAction == ParsedAction.TRANSFER)
                && !isFullTransferCommand();
    }

    public boolean canAttemptMenuShortcut() {
        return !outOfScopeDetected
                && !confirmationHandled
                && resolvedAction == ParsedAction.UNKNOWN
                && followUpDraft == null;
    }

    /** A reply that already continued a suggestion or an active draft needs no question. */
    public boolean canAskRoutingClarification() {
        return routingAlternative != null && !confirmationHandled && followUpDraft == null;
    }

    public boolean canAttemptLlmFallback() {
        return !outOfScopeDetected
                && !confirmationHandled
                && resolvedAction == ParsedAction.UNKNOWN
                && !singleWord;
    }

    public ResolvedChatIntent toResolvedIntent() {
        return new ResolvedChatIntent(
                userId,
                rawRequest,
                effectiveRequest,
                message,
                routingTier,
                modelVersion,
                resolvedAction,
                resolvedAmount,
                recipientAlias,
                ewalletProvider,
                ewalletHint,
                mutationCriteria,
                outOfScopeDetected,
                followUpDraft,
                followUpSlots,
                confirmationResponse,
                confirmationOutcome
        );
    }

    private static String resolveProviderTier(String providerId) {
        boolean isTier1Slm = AssistantModelVersionEnum.ONNX_BERT.getVersion().equals(providerId);
        return isTier1Slm ? AssistantRoutingTierEnum.TIER_1_SLM.name() : AssistantRoutingTierEnum.TIER_2_LLM.name();
    }
}
