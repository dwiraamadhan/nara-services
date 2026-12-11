package id.bni.nara.module.assistant.model.constants;

/**
 * Deterministic rejection reason codes emitted by Guardrail Layer 1 pre-filtering.
 */
public enum PromptGuardrailRejectionReasonEnum {
    PRE_FILTER_BLANK,
    PRE_FILTER_NO_WORDS,
    PRE_FILTER_GIBBERISH,
    PRE_FILTER_PROMPT_INJECTION
}
