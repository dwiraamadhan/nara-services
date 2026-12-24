package id.bni.nara.module.assistant.repository.projection;

import java.math.BigDecimal;

public interface LatestSessionIntentProjection {

    String getId();

    String getOutcomeCode();

    String getExtractedAlias();

    BigDecimal getExtractedAmount();

    String getCandidatesJson();

    String getMessageRedacted();

    Number getFresh();

    default boolean isFreshFlag() {
        return getFresh() != null && getFresh().intValue() == 1;
    }
}
