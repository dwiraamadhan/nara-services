package id.bni.nara.module.assistant.model.dto.response;

public sealed interface AssistantPayload permits
        AssistantTransferPayload,
        AssistantDisambiguationPayload,
        AssistantNotFoundPayload,
        AssistantInsufficientBalancePayload,
        AssistantTopupBillPayload,
        AssistantTopupBillMultiPayload,
        AssistantMutationQueryPayload,
        AssistantSpendingAnomalyPayload,
        AssistantQuestProgressPayload,
        AssistantNavigationPayload {
    String kind();
}
