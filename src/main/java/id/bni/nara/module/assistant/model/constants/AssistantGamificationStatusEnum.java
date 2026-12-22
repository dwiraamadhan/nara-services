package id.bni.nara.module.assistant.model.constants;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Status identifiers referenced by the assistant when evaluating user gamification rewards.
 */
@Getter
@RequiredArgsConstructor
public enum AssistantGamificationStatusEnum {

    VOUCHER_AVAILABLE("AVAILABLE"),
    QUEST_CLAIMED("CLAIMED"),
    QUEST_EXPIRED("EXPIRED");

    private final String value;

    public boolean matches(String status) {
        return value.equals(status);
    }
}
