package id.bni.nara.module.assistant.model.constants;

import java.util.Locale;
import java.util.Optional;

public enum EwalletDraftStateEnum {
    ACTIVE,
    USED,
    EXPIRED,
    CANCELLED;

    public static Optional<EwalletDraftStateEnum> fromCode(String rawState) {
        if (rawState == null || rawState.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(rawState.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
