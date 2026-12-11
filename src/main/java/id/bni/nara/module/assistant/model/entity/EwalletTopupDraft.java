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
@Table(name = "EWALLET_TOPUP_DRAFTS")
@Getter
@Setter
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class EwalletTopupDraft {

    @EqualsAndHashCode.Include
    @Id
    @Column(name = "id", nullable = false, length = 36)
    private String id;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    @NotBlank(message = "Token hash cannot be blank")
    private String tokenHash;

    @Column(name = "user_id", nullable = false, length = 36)
    @NotBlank(message = "User ID cannot be blank")
    private String userId;

    @Column(name = "intent_id", length = 36)
    private String intentId;

    @Column(name = "ewallet_account_id", nullable = false, length = 36)
    @NotBlank(message = "E-wallet account ID cannot be blank")
    private String ewalletAccountId;

    @Column(name = "source_account_id", length = 36)
    private String sourceAccountId;

    @Column(name = "amount", precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "fee_amount", nullable = false, precision = 18, scale = 2)
    @NotNull(message = "Fee amount cannot be null")
    private BigDecimal feeAmount;

    @Column(name = "expires_at", nullable = false)
    @NotNull(message = "Expires at cannot be null")
    private OffsetDateTime expiresAt;

    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;

    @Column(name = "created_at", nullable = false)
    @NotNull(message = "Created timestamp cannot be null")
    private OffsetDateTime createdAt;
}
