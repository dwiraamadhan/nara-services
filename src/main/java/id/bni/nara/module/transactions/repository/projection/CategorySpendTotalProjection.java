package id.bni.nara.module.transactions.repository.projection;

import java.math.BigDecimal;

public interface CategorySpendTotalProjection {

    String getCategoryCode();

    BigDecimal getCurrentAmount();
}
