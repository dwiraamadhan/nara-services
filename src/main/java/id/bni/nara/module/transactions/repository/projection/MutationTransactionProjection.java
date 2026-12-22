package id.bni.nara.module.transactions.repository.projection;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public interface MutationTransactionProjection {

    Long getLedgerEntryId();

    String getAccountId();

    String getPeriodYm();

    /**
     * UTC wall-clock time. Native queries hand back Oracle's raw TIMESTAMPTZ, which Spring cannot
     * project to OffsetDateTime, so the query converts with SYS_EXTRACT_UTC to a plain TIMESTAMP.
     */
    LocalDateTime getCreatedAtUtc();

    String getEntryType();

    String getCategoryCode();

    String getMerchantName();

    String getDescription();

    String getMethodCode();

    String getStatus();

    BigDecimal getAmount();
}
