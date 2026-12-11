package id.bni.nara.module.transactions.repository.projection;

import java.math.BigDecimal;

public interface MutationAggregateProjection {

    BigDecimal getTotalAmount();

    Long getTransactionCount();
}
