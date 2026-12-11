package id.bni.nara.module.assistant.model.constants;

import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedAction;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;
import java.util.Locale;

/**
 * Maps external/local NLU action labels to internal {@link ParsedAction} enum constants.
 */
@Getter
@RequiredArgsConstructor
public enum AssistantLlmActionEnum {

    TRANSFER(ParsedAction.TRANSFER),
    TOPUP_EWALLET(ParsedAction.TOPUP_EWALLET),
    TOPUP_BILL(ParsedAction.TOPUP_EWALLET),
    MUTATION_QUERY(ParsedAction.MUTATION_QUERY),
    SPENDING_ANOMALY(ParsedAction.SPENDING_ANOMALY),
    QUEST_PROGRESS(ParsedAction.QUEST_PROGRESS);

    private final ParsedAction parsedAction;

    public static ParsedAction toParsedAction(String rawAction) {
        if (rawAction == null || rawAction.isBlank()) {
            return ParsedAction.UNKNOWN;
        }
        String normalized = rawAction.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(entry -> entry.name().equals(normalized))
                .map(AssistantLlmActionEnum::getParsedAction)
                .findFirst()
                .orElse(ParsedAction.UNKNOWN);
    }
}
