package id.bni.nara.module.assistant.model.dto.internal;

import id.bni.nara.module.transfers.repository.projection.RecipientWithBankProjection;

import java.util.List;

/**
 * Internal lookup result pairing matched recipients with whether fuzzy matching was used.
 */
public record RecipientLookupResult(
        List<RecipientWithBankProjection> matches,
        boolean fuzzy
) {
}
