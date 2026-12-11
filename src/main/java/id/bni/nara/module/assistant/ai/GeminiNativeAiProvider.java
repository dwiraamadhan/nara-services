package id.bni.nara.module.assistant.ai;

import id.bni.nara.common.config.AiProviderProperties;
// [STT temporarily disabled]
// import id.bni.nara.common.exception.error.BusinessException;
// import id.bni.nara.module.assistant.model.constants.AssistantErrorEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// [STT temporarily disabled]
// import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Native Google Gemini API provider (enabled when NARA_AI_PROVIDER=gemini).
 */
@Component
public class GeminiNativeAiProvider implements LlmNluProvider /* [STT temporarily disabled], VoiceSttProvider */ {

    private static final Logger log = LoggerFactory.getLogger(GeminiNativeAiProvider.class);

    private static final String SYSTEM_PROMPT = """
            Extract Indonesian banking assistant intent as strict JSON ONLY.
            Keys: action (TRANSFER|TOPUP_EWALLET|MUTATION_QUERY|SPENDING_ANOMALY|QUEST_PROGRESS|GENERAL_HELP),
            recipientAlias, amount (integer IDR), ewalletProvider (GOPAY|OVO|LINKAJA), ewalletHint,
            categoryCode, period (YYYY-MM), keywordFilter, confidence (0.0-1.0).
            """;

    private final RestClient.Builder restClientBuilder;
    private final ObjectMapper objectMapper;
    private final AiProviderProperties props;

    public GeminiNativeAiProvider(
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper,
            AiProviderProperties props
    ) {
        this.restClientBuilder = restClientBuilder;
        this.objectMapper = objectMapper;
        this.props = props;
    }

    @Override
    public String providerId() {
        return "gemini";
    }

    @Override
    public boolean isEnabled() {
        boolean configuredAsPrimaryOrFallback = "gemini".equalsIgnoreCase(props.provider())
                || ("onnx-local".equalsIgnoreCase(props.provider()) && props.cloudFallbackEnabled());
        return configuredAsPrimaryOrFallback
                && props.apiKey() != null && !props.apiKey().isBlank();
    }

    // [STT temporarily disabled]
    // public boolean isSttEnabled() {
    //     if (props.stt() == null) return isEnabled();
    //     String sttProv = props.stt().provider() != null ? props.stt().provider() : props.provider();
    //     String sttKey = (props.stt().apiKey() != null && !props.stt().apiKey().isBlank())
    //             ? props.stt().apiKey() : props.apiKey();
    //     return "gemini".equalsIgnoreCase(sttProv) && sttKey != null && !sttKey.isBlank();
    // }

    @Override
    public Optional<ExtractedNluIntent> extractIntent(String sanitizedMessage) {
        if (!isEnabled() || sanitizedMessage == null || sanitizedMessage.isBlank()) {
            return Optional.empty();
        }
        try {
            String baseUrl = resolveBaseUrl(props.baseUrl());
            String model = (props.chatModel() != null && !props.chatModel().isBlank())
                    ? props.chatModel() : "gemini-2.5-flash";

            Map<String, Object> payload = Map.of(
                    "contents", List.of(Map.of(
                            "parts", List.of(Map.of("text", SYSTEM_PROMPT + "\nUser: " + sanitizedMessage))
                    )),
                    "generationConfig", Map.of(
                            "temperature", 0.0,
                            "maxOutputTokens", 150,
                            "responseMimeType", "application/json"
                    )
            );

            RestClient client = restClientBuilder.baseUrl(baseUrl).build();
            String raw = client.post()
                    .uri("/models/{model}:generateContent", model)
                    .header("x-goog-api-key", props.apiKey().trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(String.class);

            if (raw == null || raw.isBlank()) return Optional.empty();
            JsonNode root = objectMapper.readTree(raw);
            String text = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asString("");
            if (text.isBlank()) return Optional.empty();
            return Optional.ofNullable(objectMapper.readValue(text.trim(), ExtractedNluIntent.class));
        } catch (Exception ex) {
            log.warn("Gemini NLU call failed: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    // [STT temporarily disabled]
    // @Override
    // public String transcribe(byte[] audioBytes, String filename, String contentType) {
    //     if (!isSttEnabled()) {
    //         throw AssistantErrorEnum.STT_PROVIDER_UNAVAILABLE.toException();
    //     }
    //     try {
    //         String baseUrl = resolveBaseUrl(
    //                 props.stt() != null && props.stt().baseUrl() != null ? props.stt().baseUrl() : props.baseUrl()
    //         );
    //         String key = (props.stt() != null && props.stt().apiKey() != null && !props.stt().apiKey().isBlank())
    //                 ? props.stt().apiKey() : props.apiKey();
    //         String model = (props.stt() != null && props.stt().model() != null && !props.stt().model().isBlank())
    //                 ? props.stt().model() : "gemini-2.5-flash";
    //         String mime = (contentType != null && !contentType.isBlank()) ? contentType : "audio/mp4";
    //
    //         Map<String, Object> payload = Map.of(
    //                 "contents", List.of(Map.of(
    //                         "parts", List.of(
    //                                 Map.of("text", "Transkripsikan audio berbahasa Indonesia ini apa adanya tanpa komentar tambahan."),
    //                                 Map.of("inlineData", Map.of(
    //                                         "mimeType", mime,
    //                                         "data", Base64.getEncoder().encodeToString(audioBytes)
    //                                 ))
    //                         )
    //                 ))
    //         );
    //
    //         RestClient client = restClientBuilder.baseUrl(baseUrl).build();
    //         String raw = client.post()
    //                 .uri("/models/{model}:generateContent", model)
    //                 .header("x-goog-api-key", key.trim())
    //                 .contentType(MediaType.APPLICATION_JSON)
    //                 .body(payload)
    //                 .retrieve()
    //                 .body(String.class);
    //
    //         if (raw == null || raw.isBlank()) return "";
    //         JsonNode root = objectMapper.readTree(raw);
    //         return root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asString("").trim();
    //     } catch (BusinessException ex) {
    //         throw ex;
    //     } catch (Exception ex) {
    //         log.warn("Gemini STT call failed: {}", ex.getMessage());
    //         throw AssistantErrorEnum.STT_TRANSCRIPTION_FAILED.toException();
    //     }
    // }

    private String resolveBaseUrl(String configured) {
        if (configured == null || configured.isBlank() || configured.contains("sumopod")) {
            return "https://generativelanguage.googleapis.com/v1beta";
        }
        return configured.endsWith("/") ? configured.substring(0, configured.length() - 1) : configured;
    }
}
