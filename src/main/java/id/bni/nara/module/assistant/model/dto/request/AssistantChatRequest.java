package id.bni.nara.module.assistant.model.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AssistantChatRequest(
        @NotBlank(message = "Session ID is required.")
        @Size(max = 64, message = "Session ID must be at most 64 characters.") String sessionId,
        @NotBlank(message = "Message cannot be blank.")
        @Size(max = 500, message = "Message must be at most 500 characters.") String message,
        @Size(max = 64, message = "Preferred source account ID must be at most 64 characters.") String preferredSourceAccountId,
        @Size(max = 64, message = "Selected option ID must be at most 64 characters.") String selectedOptionId,
        AssistantClientIntentHintDto intentHint
) {}
