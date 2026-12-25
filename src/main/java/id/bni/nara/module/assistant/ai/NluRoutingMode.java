package id.bni.nara.module.assistant.ai;

import java.util.Locale;

/**
 * How the local ONNX model takes part in routing when the Tier-0 regex already produced an intent.
 * <ul>
 *   <li>{@code OFF}: the model only runs when Tier-0 returns UNKNOWN (original behaviour).</li>
 *   <li>{@code SHADOW}: the model also runs on Tier-0 hits and disagreements are logged, but the
 *       reply is still decided by Tier-0 alone.</li>
 *   <li>{@code ASK}: when the model reads another banking intent, the user is asked which one they meant,
 *       unless both only show data (the model is followed); a confident out-of-scope opinion drops a weak
 *       keyword hit.</li>
 *   <li>{@code ENFORCE}: disagreements are resolved by {@link NluRoutingPolicy}.</li>
 * </ul>
 */
public enum NluRoutingMode {
    OFF, SHADOW, ASK, ENFORCE;

    /** Unknown or blank values fall back to SHADOW, the safe observing mode. */
    public static NluRoutingMode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return SHADOW;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "off", "disabled", "false" -> OFF;
            case "ask" -> ASK;
            case "enforce", "on", "true" -> ENFORCE;
            default -> SHADOW;
        };
    }
}
