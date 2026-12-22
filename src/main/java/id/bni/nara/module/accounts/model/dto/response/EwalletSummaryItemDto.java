package id.bni.nara.module.accounts.model.dto.response;

import java.math.BigDecimal;

public record EwalletSummaryItemDto(
        String id,
        String providerCode,
        String providerName,
        boolean isLinked,
        BigDecimal balance,
        String maskedPhoneNumber
) {
}
