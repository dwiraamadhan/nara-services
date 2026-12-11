package id.bni.nara.module.assistant.ai;

import id.bni.nara.common.config.AiProviderProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class AiProviderRouter {

    private final AiProviderProperties props;
    private final OnnxLocalNluProvider onnxLocal;
    private final OpenAiCompatibleAiProvider openAiCompatible;
    private final GeminiNativeAiProvider geminiNative;
    private final DisabledAiProvider disabled;

    @Autowired
    public AiProviderRouter(
            AiProviderProperties props,
            OnnxLocalNluProvider onnxLocal,
            OpenAiCompatibleAiProvider openAiCompatible,
            GeminiNativeAiProvider geminiNative,
            DisabledAiProvider disabled
    ) {
        this.props = props;
        this.onnxLocal = onnxLocal;
        this.openAiCompatible = openAiCompatible;
        this.geminiNative = geminiNative;
        this.disabled = disabled;
    }

    public AiProviderRouter(
            AiProviderProperties props,
            OpenAiCompatibleAiProvider openAiCompatible,
            GeminiNativeAiProvider geminiNative,
            DisabledAiProvider disabled
    ) {
        this(props, null, openAiCompatible, geminiNative, disabled);
    }

    public LlmNluProvider activeLlmProvider() {
        String p = props.provider() == null ? "disabled" : props.provider().trim().toLowerCase();
        return switch (p) {
            case "onnx-local" -> {
                if (onnxLocal != null && onnxLocal.isEnabled()) {
                    yield onnxLocal;
                }
                if (props.cloudFallbackEnabled()) {
                    if (openAiCompatible.isEnabled()) yield openAiCompatible;
                    if (geminiNative.isEnabled()) yield geminiNative;
                }
                yield disabled;
            }
            case "openai-compatible" -> openAiCompatible.isEnabled() ? openAiCompatible : disabled;
            case "gemini" -> geminiNative.isEnabled() ? geminiNative : disabled;
            default -> disabled;
        };
    }

    /**
     * Local-model analysis for messages Tier-0 already matched. Present only when the provider is
     * {@code onnx-local}, the model is loaded, and the routing mode is not OFF. Cloud providers are never
     * called here, to avoid paying for a request on every message.
     */
    public Optional<OnnxLocalNluProvider.Analysis> onnxAnalysisForRouting(String message) {
        if (onnxLocal == null || !onnxLocal.isEnabled()
                || props.provider() == null || !"onnx-local".equalsIgnoreCase(props.provider().trim())
                || onnxLocal.routingMode() == NluRoutingMode.OFF) {
            return Optional.empty();
        }
        return Optional.of(onnxLocal.analyze(message));
    }

    public NluRoutingMode onnxRoutingMode() {
        return onnxLocal == null ? NluRoutingMode.OFF : onnxLocal.routingMode();
    }

    // [STT temporarily disabled]
    // public VoiceSttProvider activeSttProvider() {
    //     String p = (props.stt() != null && props.stt().provider() != null && !props.stt().provider().isBlank())
    //             ? props.stt().provider().trim().toLowerCase()
    //             : (props.provider() == null ? "disabled" : props.provider().trim().toLowerCase());
    //     return switch (p) {
    //         case "onnx-local" -> openAiCompatible.isSttEnabled()
    //                 ? openAiCompatible
    //                 : (geminiNative.isSttEnabled() ? geminiNative : disabled);
    //         case "openai-compatible" -> openAiCompatible.isSttEnabled() ? openAiCompatible : disabled;
    //         case "gemini" -> geminiNative.isSttEnabled() ? geminiNative : disabled;
    //         default -> disabled;
    //     };
    // }

    public Optional<ExtractedNluIntent> extractFallbackIntent(String message) {
        return activeLlmProvider().extractIntent(message);
    }

    // [STT temporarily disabled]
    // public String transcribeAudio(byte[] audioBytes, String filename, String contentType) {
    //     return activeSttProvider().transcribe(audioBytes, filename, contentType);
    // }
}
