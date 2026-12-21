package id.bni.nara.module.assistant.model.dto.response;

import java.util.List;

/** Buttons that open app screens; ids come from {@code AssistantMenuShortcutEnum}. */
public record AssistantNavigationPayload(
        String kind,
        List<Shortcut> shortcuts
) implements AssistantPayload {

    public record Shortcut(String id, String label) {}
}
