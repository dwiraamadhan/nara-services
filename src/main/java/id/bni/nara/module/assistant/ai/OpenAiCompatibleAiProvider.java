package id.bni.nara.module.assistant.ai;

import id.bni.nara.common.config.AiProviderProperties;
import id.bni.nara.common.config.PiiRedactionLoggingFilter;
import id.bni.nara.common.exception.error.BusinessException;
import id.bni.nara.module.assistant.model.constants.AssistantErrorEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * OpenAI-compatible NLU & Whisper STT client.
 * Default base URL points to Sumopod (https://ai.sumopod.com/v1),
 * and can be switched via NARA_AI_BASE_URL / NARA_AI_API_KEY / NARA_AI_CHAT_MODEL
 * to OpenAI, Groq, OpenRouter, or local Ollama/vLLM without code changes.
 */
@Component
public class OpenAiCompatibleAiProvider implements LlmNluProvider, VoiceSttProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleAiProvider.class);

    /** Zero-PII domain vocabulary hint for Whisper STT (Groq/OpenAI) to prevent mishearing BNI/wondr terms. */
    static final String STT_DOMAIN_PROMPT =
            "NARA Sahabat Wondr by BNI. Transfer, BI-FAST, QRIS, Taplus, Taplus Muda, Taplus Bisnis, "
                    + "Deposito, Giro, DPLK Simponi, Kartu Kredit. Isi GoPay, OVO, LinkAja, DANA, ShopeePay, e-wallet. "
                    + "Mutasi, pengeluaran, pemasukan, anomali, boros, Quest, Healthy XP, wondr Wrapped, wondr Poin. "
                    + "Nominal: rupiah, ribu, juta, gopek, cepek, gocap, goban, ceban, goceng, seceng.";

    private static final String SYSTEM_PROMPT = """
            You are NARA intent extractor for an Indonesian banking assistant (READ-ONLY).
            Never compute financial totals or invent account numbers.
            Return ONLY valid JSON with keys:
            action (TRANSFER|TOPUP_EWALLET|MUTATION_QUERY|SPENDING_ANOMALY|QUEST_PROGRESS|GENERAL_HELP),
            recipientAlias (string or null),
            amount (integer IDR or null),
            ewalletProvider (GOPAY|OVO|LINKAJA or null),
            ewalletHint (string or null),
            categoryCode (FOOD_BEVERAGE|TRANSPORT|SHOPPING|TOPUP|OUTGOING_TRANSFER|HEALTH|SALARY or null),
            period (YYYY-MM or null),
            keywordFilter (string or null),
            confidence (number 0.0-1.0).
            """;

    private final RestClient.Builder restClientBuilder;
    private final ObjectMapper objectMapper;
    private final AiProviderProperties props;

    public OpenAiCompatibleAiProvider(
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
        return "openai-compatible";
    }

    @Override
    public boolean isEnabled() {
        boolean configuredAsPrimaryOrFallback = "openai-compatible".equalsIgnoreCase(props.provider())
                || ("onnx-local".equalsIgnoreCase(props.provider()) && props.cloudFallbackEnabled());
        return configuredAsPrimaryOrFallback
                && props.apiKey() != null && !props.apiKey().isBlank()
                && props.baseUrl() != null && !props.baseUrl().isBlank();
    }

    /**
     * The chat key may only go to the chat host. When STT has its own host (e.g. Groq) it needs its
     * own key; otherwise the chat provider's key would be sent to another vendor.
     */
    private String sttApiKey() {
        if (props.stt() == null) return props.apiKey();
        if (props.stt().apiKey() != null && !props.stt().apiKey().isBlank()) return props.stt().apiKey();
        boolean ownHost = props.stt().baseUrl() != null && !props.stt().baseUrl().isBlank();
        return ownHost ? null : props.apiKey();
    }

    public boolean isSttEnabled() {
        if (props.stt() == null) return isEnabled();
        String sttProv = props.stt().provider() != null ? props.stt().provider() : props.provider();
        String sttKey = sttApiKey();
        String sttUrl = (props.stt().baseUrl() != null && !props.stt().baseUrl().isBlank())
                ? props.stt().baseUrl() : props.baseUrl();
        return "openai-compatible".equalsIgnoreCase(sttProv)
                && sttKey != null && !sttKey.isBlank()
                && sttUrl != null && !sttUrl.isBlank();
    }

    @Override
    public Optional<ExtractedNluIntent> extractIntent(String message) {
        String sanitizedMessage = PiiRedactionLoggingFilter.redact(message);
        if (!isEnabled() || sanitizedMessage == null || sanitizedMessage.isBlank()) {
            return Optional.empty();
        }
        try {
            String baseUrl = trimTrailingSlash(props.baseUrl());
            RestClient client = restClientBuilder.baseUrl(baseUrl).build();
            String model = (props.chatModel() != null && !props.chatModel().isBlank())
                    ? props.chatModel() : "gpt-4o-mini";

            Map<String, Object> body = Map.of(
                    "model", model,
                    "temperature", 0.0,
                    "max_tokens", 120,
                    "response_format", Map.of("type", "json_object"),
                    "messages", List.of(
                            Map.of("role", "system", "content", SYSTEM_PROMPT),
                            Map.of("role", "user", "content", sanitizedMessage)
                    )
            );

            String rawResponse = client.post()
                    .uri("/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + props.apiKey().trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);

            if (rawResponse == null || rawResponse.isBlank()) {
                return Optional.empty();
            }

            JsonNode root = objectMapper.readTree(rawResponse);
            String content = root.path("choices").path(0).path("message").path("content").asString("");
            if (content.isBlank()) {
                return Optional.empty();
            }
            String cleanJson = stripMarkdownCodeFences(content);
            ExtractedNluIntent parsed = objectMapper.readValue(cleanJson, ExtractedNluIntent.class);
            return Optional.ofNullable(parsed);
        } catch (Exception ex) {
            log.warn("OpenAI-compatible NLU call failed, falling back gracefully: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public String transcribe(byte[] audioBytes, String filename, String contentType) {
        if (!isSttEnabled()) {
            throw AssistantErrorEnum.STT_PROVIDER_UNAVAILABLE.toException();
        }
        try {
            String sttUrl = trimTrailingSlash(
                    (props.stt() != null && props.stt().baseUrl() != null && !props.stt().baseUrl().isBlank())
                            ? props.stt().baseUrl() : props.baseUrl()
            );
            String sttKey = sttApiKey();
            String sttModel = (props.stt() != null && props.stt().model() != null && !props.stt().model().isBlank())
                    ? props.stt().model() : "whisper-1";

            String safeName = (filename != null && !filename.isBlank()) ? filename : "voice-command.m4a";
            MediaType fileMediaType = (contentType != null && !contentType.isBlank())
                    ? MediaType.parseMediaType(contentType)
                    : MediaType.parseMediaType("audio/m4a");

            HttpHeaders fileHeaders = new HttpHeaders();
            fileHeaders.setContentType(fileMediaType);
            ByteArrayResource resource = new ByteArrayResource(audioBytes) {
                @Override
                public String getFilename() {
                    return safeName;
                }
            };

            MultiValueMap<String, Object> multipart = new LinkedMultiValueMap<>();
            multipart.add("file", new HttpEntity<>(resource, fileHeaders));
            multipart.add("model", sttModel);
            multipart.add("language", "id");
            multipart.add("prompt", STT_DOMAIN_PROMPT);

            RestClient client = restClientBuilder.baseUrl(sttUrl).build();
            String rawResponse = client.post()
                    .uri("/audio/transcriptions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + sttKey.trim())
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(multipart)
                    .retrieve()
                    .body(String.class);

            if (rawResponse == null || rawResponse.isBlank()) {
                return "";
            }
            JsonNode root = objectMapper.readTree(rawResponse);
            return root.path("text").asString("").trim();
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("OpenAI-compatible STT call failed: {}", ex.getMessage());
            throw AssistantErrorEnum.STT_TRANSCRIPTION_FAILED.toException();
        }
    }

    private static String trimTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String stripMarkdownCodeFences(String text) {
        String s = text.trim();
        if (s.startsWith("```")) {
            int firstNewline = s.indexOf('\n');
            if (firstNewline > 0) s = s.substring(firstNewline + 1);
            if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
        }
        return s.trim();
    }
}
