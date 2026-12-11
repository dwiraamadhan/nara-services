package id.bni.nara.module.assistant.model.constants;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum AssistantErrorDetailKeyEnum {

    REASON("reason"),
    EXPECTED_AMOUNT("expectedAmount"),
    REQUESTED_AMOUNT("requestedAmount"),
    REQUIRED_AMOUNT("requiredAmount"),
    AVAILABLE_BALANCE("availableBalance"),
    MIN_AMOUNT("minAmount"),
    MAX_AMOUNT("maxAmount"),
    PROVIDER_CODE("providerCode");

    private final String key;
}
