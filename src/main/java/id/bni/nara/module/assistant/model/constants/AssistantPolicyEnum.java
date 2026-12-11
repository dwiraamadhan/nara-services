package id.bni.nara.module.assistant.model.constants;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum AssistantPolicyEnum {

    DRAFT_TTL_MINUTES(5L),
    EXTREME_TRANSFER_MULTIPLIER(5L),
    DEFAULT_TYPICAL_TRANSFER(1_000_000L),
    ANOMALY_THRESHOLD_PCT(20L),
    MAX_ANOMALY_ITEMS(3L),
    MAX_SUGGESTED_QUESTS(2L),
    MAX_REDACTED_MESSAGE_LENGTH(480L),
    LLM_MIN_CONFIDENCE_PERCENT(45L);

    private final long value;

    public int asInt() {
        return Math.toIntExact(value);
    }

    public double asPercentRate() {
        return value / 100.0;
    }
}
