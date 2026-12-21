package id.bni.nara.unit;

import id.bni.nara.common.config.RateLimitFilter;
import id.bni.nara.module.assistant.model.dto.request.AssistantChatRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantInputLimitsTest {

    @Test
    void chatMessageLongerThan500CharactersIsRejected() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            assertThat(validator.validate(new AssistantChatRequest("ses_01", "a".repeat(500), null, null, null))).isEmpty();
            assertThat(validator.validate(new AssistantChatRequest("ses_01", "a".repeat(501), null, null, null)))
                    .extracting(v -> v.getPropertyPath().toString())
                    .containsExactly("message");
            assertThat(validator.validate(new AssistantChatRequest("s".repeat(65), "halo", null, null, null)))
                    .extracting(v -> v.getPropertyPath().toString())
                    .containsExactly("sessionId");
        }
    }

    @Test
    void chatIsRateLimitedTo30PerMinuteAndVoiceTo10() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(new ObjectMapper());
        assertThat(lastStatusAfter(filter, "/api/v1/assistant/chat", 30)).isEqualTo(200);
        assertThat(lastStatusAfter(filter, "/api/v1/assistant/chat", 1)).isEqualTo(429);
        assertThat(lastStatusAfter(filter, "/api/v1/assistant/voice", 10)).isEqualTo(200);
        assertThat(lastStatusAfter(filter, "/api/v1/assistant/voice", 1)).isEqualTo(429);
    }

    private static int lastStatusAfter(RateLimitFilter filter, String path, int calls) throws Exception {
        int status = 0;
        for (int i = 0; i < calls; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
            request.setRemoteAddr("10.0.0.1");
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            status = response.getStatus();
        }
        return status;
    }
}
