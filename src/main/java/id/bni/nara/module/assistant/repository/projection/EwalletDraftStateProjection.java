package id.bni.nara.module.assistant.repository.projection;

import java.math.BigDecimal;

public interface EwalletDraftStateProjection {

    String getId();

    String getUserId();

    String getEwalletAccountId();

    String getSourceAccountId();

    String getIntentId();

    BigDecimal getAmount();

    BigDecimal getFeeAmount();

    String getDraftState();
}
