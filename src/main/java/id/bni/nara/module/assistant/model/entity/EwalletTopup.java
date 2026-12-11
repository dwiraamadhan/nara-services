package id.bni.nara.module.assistant.model.entity;

import id.bni.nara.module.assistant.model.constants.EwalletTopupStatusEnum;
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
@Table(name = "EWALLET_TOPUPS", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"user_id", "idempotency_key"})
})
@Getter
@Setter
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class EwalletTopup {

    @EqualsAndHashCode.Include
    @Id
    @Column(name = "id", nullable = false, length = 36)
    private String id;

    @Column(name = "ref_id", nullable = false, unique = true, length = 40)
    @NotBlank(message = "Reference ID cannot be blank")
    private String refId;

    @Column(name = "user_id", nullable = false, length = 36)
    @NotBlank(message = "User ID cannot be blank")
    private String userId;

    @Column(name = "draft_id", nullable = false, unique = true, length = 36)
    @NotBlank(message = "Draft ID cannot be blank")
    private String draftId;

    @Column(name = "ewallet_account_id", nullable = false, length = 36)
    @NotBlank(message = "E-wallet account ID cannot be blank")
    private String ewalletAccountId;

    @Column(name = "source_account_id", nullable = false, length = 36)
    @NotBlank(message = "Source account ID cannot be blank")
    private String sourceAccountId;

    @Column(name = "intent_id", length = 36)
    private String intentId;

    @Column(name = "amount", nullable = false, precision = 18, scale = 2)
    @NotNull(message = "Amount cannot be null")
    private BigDecimal amount;

    @Column(name = "fee_amount", nullable = false, precision = 18, scale = 2)
    @NotNull(message = "Fee amount cannot be null")
    private BigDecimal feeAmount;

    @Column(name = "total_amount", precision = 18, scale = 2, insertable = false, updatable = false)
    private BigDecimal totalAmount;

    @Builder.Default
    @Column(name = "status", nullable = false, length = 12)
    @NotBlank(message = "Status cannot be blank")
    private String status = EwalletTopupStatusEnum.SUCCESS.name();

    @Column(name = "idempotency_key", nullable = false, length = 64)
    @NotBlank(message = "Idempotency key cannot be blank")
    private String idempotencyKey;

    @Column(name = "pin_verified_at", nullable = false)
    @NotNull(message = "PIN verification timestamp cannot be null")
    private OffsetDateTime pinVerifiedAt;

    @Column(name = "created_at", nullable = false)
    @NotNull(message = "Created timestamp cannot be null")
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    @NotNull(message = "Updated timestamp cannot be null")
    private OffsetDateTime updatedAt;
}
