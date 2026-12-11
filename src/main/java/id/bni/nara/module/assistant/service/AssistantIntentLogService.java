package id.bni.nara.module.assistant.service;

import id.bni.nara.common.config.PiiRedactionLoggingFilter;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.assistant.mapper.AssistantMapper;
import id.bni.nara.module.assistant.model.constants.AssistantPolicyEnum;
import id.bni.nara.module.assistant.model.dto.response.AssistantDisambiguationPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantPayload;
import id.bni.nara.module.assistant.model.entity.AssistantIntentLog;
import id.bni.nara.module.assistant.repository.AssistantIntentLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Persists redacted NLU audit logs to {@code ASSISTANT_INTENT_LOGS}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssistantIntentLogService {

    private final AssistantIntentLogRepository assistantIntentLogRepository;
    private final AssistantMapper assistantMapper;
    private final ObjectMapper objectMapper;

    @Transactional
    public void recordIntentLog(
            String userId,
            String intentId,
            String parentIntentId,
            String sessionId,
            String inputChannel,
            String detectedAction,
            String outcomeCode,
            String extractedAlias,
            Long extractedAmount,
            String rawMessage,
            String modelVersion,
            String routingTier,
            long latencyMs,
            AssistantPayload payload
    ) {
        String redactedMessage = redactAndTruncateMessage(rawMessage);
        String candidatesJson = serializeCandidatesIfDisambiguation(payload);

        AssistantIntentLog intentLog = assistantMapper.toAssistantIntentLog(
                userId,
                intentId,
                parentIntentId,
                sessionId,
                inputChannel,
                detectedAction,
                outcomeCode,
                extractedAlias,
                extractedAmount,
                candidatesJson,
                redactedMessage,
                modelVersion,
                routingTier,
                latencyMs,
                WibTimeUtil.nowWib()
        );
        assistantIntentLogRepository.save(intentLog);
    }

    private String redactAndTruncateMessage(String rawMessage) {
        int maxRedactedLength = AssistantPolicyEnum.MAX_REDACTED_MESSAGE_LENGTH.asInt();
        String redactedMessage = PiiRedactionLoggingFilter.redact(rawMessage);
        return redactedMessage.length() > maxRedactedLength
                ? redactedMessage.substring(0, maxRedactedLength)
                : redactedMessage;
    }

    private String serializeCandidatesIfDisambiguation(AssistantPayload payload) {
        if (!(payload instanceof AssistantDisambiguationPayload disambiguation)) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(disambiguation.candidates());
        } catch (Exception ex) {
            log.debug("[AssistantIntentLog] Failed to serialize disambiguation candidates: {}", ex.getMessage());
            return null;
        }
    }
}
