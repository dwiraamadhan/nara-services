package id.bni.nara.module.assistant.model.dto.response;

import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;

public record AssistantChatResponse(
        String intentId,
        String intentType,
        String replyText,
        AssistantPayload payload
) {

    public static AssistantChatResponse of(
            String intentId,
            AssistantIntentTypeEnum intentType,
            String replyText,
            AssistantPayload payload
    ) {
        return new AssistantChatResponse(intentId, intentType.name(), replyText, payload);
    }

    public static AssistantChatResponse textOnly(
            String intentId,
            AssistantIntentTypeEnum intentType,
            String replyText
    ) {
        return new AssistantChatResponse(intentId, intentType.name(), replyText, null);
    }

    public boolean isIntentType(AssistantIntentTypeEnum expectedType) {
        return expectedType.name().equals(intentType);
    }

    public AssistantChatResponse withReplyText(String updatedReplyText) {
        return new AssistantChatResponse(intentId, intentType, updatedReplyText, payload);
    }
}
