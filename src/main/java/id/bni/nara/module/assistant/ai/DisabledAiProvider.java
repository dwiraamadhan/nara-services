package id.bni.nara.module.assistant.ai;

// [STT temporarily disabled]
// import id.bni.nara.module.assistant.model.constants.AssistantErrorEnum;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class DisabledAiProvider implements LlmNluProvider /* [STT temporarily disabled], VoiceSttProvider */ {

    @Override
    public String providerId() {
        return "disabled";
    }

    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public Optional<ExtractedNluIntent> extractIntent(String sanitizedMessage) {
        return Optional.empty();
    }

    // [STT temporarily disabled]
    // @Override
    // public String transcribe(byte[] audioBytes, String filename, String contentType) {
    //     throw AssistantErrorEnum.STT_PROVIDER_DISABLED.toException();
    // }
}
