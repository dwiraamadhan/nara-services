package id.bni.nara.module.assistant.model.dto.internal;

import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedAction;

/**
 * Internal result produced by edge-case classification for immediate conversational replies.
 */
public record AssistantEdgeReply(
        ParsedAction action,
        AssistantChatResponse response
) {
}
