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
@Table(name = "CATEGORY_MONTHLY_BASELINES", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"user_id", "category_code"})
})
@Getter
@Setter
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CategoryMonthlyBaseline {

    @EqualsAndHashCode.Include
    @Id
    @Column(name = "id", nullable = false, length = 36)
    private String id;

    @Column(name = "user_id", nullable = false, length = 36)
    @NotBlank(message = "User ID cannot be blank")
    private String userId;

    @Column(name = "category_code", nullable = false, length = 32)
    @NotBlank(message = "Category code cannot be blank")
    private String categoryCode;

    @Column(name = "baseline_avg_amount", nullable = false, precision = 18, scale = 2)
    @NotNull(message = "Baseline average amount cannot be null")
    private BigDecimal baselineAvgAmount;

    @Builder.Default
    @Column(name = "window_periods", nullable = false)
    private Integer windowPeriods = 4;

    @Column(name = "updated_at", nullable = false)
    @NotNull(message = "Updated timestamp cannot be null")
    private OffsetDateTime updatedAt;
}
