package id.bni.nara.module.assistant.model.dto.response;

/** {@code ewalletProvider*} is set only when the target is a known e-wallet the user has not linked yet. */
public record AssistantNotFoundPayload(
        String kind,
        String queryName,
        String ewalletProviderCode,
        String ewalletProviderName
) implements AssistantPayload {}
