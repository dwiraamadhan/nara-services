package id.bni.nara.module.transactions.repository.projection;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public interface MutationTransactionProjection {

    Long getLedgerEntryId();

    String getAccountId();

    String getPeriodYm();

    OffsetDateTime getCreatedAt();

    String getEntryType();

    String getCategoryCode();

    String getMerchantName();

    String getDescription();

    String getMethodCode();

    String getStatus();

    BigDecimal getAmount();
}
