package id.bni.nara.module.transfers.repository.projection;

import java.math.BigDecimal;

public interface ActiveSessionDraftProjection {

    String getId();

    String getIntentId();

    String getRecipientId();

    String getSourceAccountId();

    BigDecimal getAmount();

    String getDestAccountHolderName();
}
