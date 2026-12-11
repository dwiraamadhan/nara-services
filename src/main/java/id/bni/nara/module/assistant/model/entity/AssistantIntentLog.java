package id.bni.nara.module.assistant.model.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "ASSISTANT_INTENT_LOGS")
@Getter
@Setter
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class AssistantIntentLog {

    @EqualsAndHashCode.Include
    @Id
    @Column(name = "id", nullable = false, length = 36)
    private String id;

    @Column(name = "user_id", nullable = false, length = 36)
    @NotBlank(message = "User ID cannot be blank")
    private String userId;

    @Column(name = "parent_intent_id", length = 36)
    private String parentIntentId;

    @Column(name = "session_id", nullable = false, length = 64)
    @NotBlank(message = "Session ID cannot be blank")
    private String sessionId;

    @Column(name = "input_channel", nullable = false, length = 10)
    @NotBlank(message = "Input channel cannot be blank")
    private String inputChannel;

    @Column(name = "detected_action", nullable = false, length = 24)
    @NotBlank(message = "Detected action cannot be blank")
    private String detectedAction;

    @Column(name = "outcome_code", nullable = false, length = 30)
    @NotBlank(message = "Outcome code cannot be blank")
    private String outcomeCode;

    @Column(name = "extracted_alias", length = 80)
    private String extractedAlias;

    @Column(name = "extracted_amount", precision = 18, scale = 2)
    private BigDecimal extractedAmount;

    @Column(name = "amount_text", length = 60)
    private String amountText;

    @Lob
    @Column(name = "candidates_json")
    private String candidatesJson;

    @Column(name = "message_redacted", length = 500)
    private String messageRedacted;

    @Column(name = "nlu_model_version", nullable = false, length = 40)
    @NotBlank(message = "NLU model version cannot be blank")
    private String nluModelVersion;

    @Column(name = "routing_tier", nullable = false, length = 20)
    @NotBlank(message = "Routing tier cannot be blank")
    private String routingTier;

    @Column(name = "latency_ms")
    private Long latencyMs;

    @Column(name = "created_at", nullable = false)
    @NotNull(message = "Created timestamp cannot be null")
    private OffsetDateTime createdAt;
}
