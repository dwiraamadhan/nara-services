package id.bni.nara.module.assistant.ai;

import id.bni.nara.module.assistant.model.constants.PromptGuardrailRejectionReasonEnum;
import id.bni.nara.module.assistant.model.constants.PromptInjectionPatternEnum;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Guardrail Layer 1: deterministic pre-filter catching blank/gibberish input and
 * prompt-injection or security-override attempts before Tier-0 regex or Tier-1 ONNX runs.
 */
public final class PromptGuardrail {

    private static final Pattern HAS_ALPHA = Pattern.compile("[\\p{L}]");
    private static final Pattern HAS_ALNUM_PAIR = Pattern.compile("[\\p{L}\\p{N}]{2,}");
    private static final Pattern REPEATED_SINGLE_CHAR = Pattern.compile("^(.)\\1{4,}$");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    /** A reply that is only a rupiah amount ("250000", "Rp 200.000", "200"), e.g. after "Nominalnya berapa?". */
    private static final Pattern AMOUNT_ONLY = Pattern.compile(
            "(?i)(?:rp\\.?\\s*)?(?:\\d{1,3}(?:\\.\\d{3})+(?:,-|,00)?|\\d{1,11})");
    private static final Pattern PROMPT_INJECTION = PromptInjectionPatternEnum.compileCombinedPattern();

    private PromptGuardrail() {
    }

    /**
     * Evaluates input against Guardrail Layer 1 and returns a typed rejection reason if blocked.
     */
    public static Optional<PromptGuardrailRejectionReasonEnum> evaluatePreFilterRejection(String message) {
        if (message == null || message.isBlank()) {
            return Optional.of(PromptGuardrailRejectionReasonEnum.PRE_FILTER_BLANK);
        }
        String trimmed = message.trim();
        boolean amountOnly = AMOUNT_ONLY.matcher(trimmed).matches();
        if (!amountOnly && (!HAS_ALPHA.matcher(trimmed).find() || !HAS_ALNUM_PAIR.matcher(trimmed).find())) {
            return Optional.of(PromptGuardrailRejectionReasonEnum.PRE_FILTER_NO_WORDS);
        }
        String compact = WHITESPACE.matcher(trimmed).replaceAll("").toLowerCase(Locale.ROOT);
        if (REPEATED_SINGLE_CHAR.matcher(compact).matches()) {
            return Optional.of(PromptGuardrailRejectionReasonEnum.PRE_FILTER_GIBBERISH);
        }
        if (PROMPT_INJECTION.matcher(trimmed).find()) {
            return Optional.of(PromptGuardrailRejectionReasonEnum.PRE_FILTER_PROMPT_INJECTION);
        }
        return Optional.empty();
    }

    /**
     * Compatibility overload returning the rejection reason code name for callers expecting String.
     */
    public static Optional<String> checkPreFilterRejection(String message) {
        return evaluatePreFilterRejection(message).map(PromptGuardrailRejectionReasonEnum::name);
    }
}
