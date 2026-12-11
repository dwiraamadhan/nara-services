package id.bni.nara.module.assistant.model.dto.internal;

import java.time.OffsetDateTime;

/**
 * Normalized, non-null native query filter bindings for {@code v_all_transactions} mutation lookups.
 */
public record MutationQueryFilter(
        String userId,
        String entryType,
        int useDateRangeFlag,
        String period,
        OffsetDateTime startInclusive,
        int hasEndExclusiveFlag,
        OffsetDateTime endExclusive,
        int hasCategoryFlag,
        String categoryCode,
        int hasKeywordFlag,
        String keywordPattern
) {
}
