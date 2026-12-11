package id.bni.nara.module.assistant.repository.projection;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public interface EwalletTopupReceiptProjection {

    String getRefId();

    BigDecimal getAmount();

    BigDecimal getFeeAmount();

    BigDecimal getTotalAmount();

    OffsetDateTime getCreatedAt();

    String getProviderName();

    String getPhoneNumber();

    String getProductName();

    String getAccountNumber();

    BigDecimal getEffectiveBalance();
}
