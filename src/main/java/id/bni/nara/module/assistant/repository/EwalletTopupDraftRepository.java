package id.bni.nara.module.assistant.repository;

import id.bni.nara.module.assistant.model.entity.EwalletTopupDraft;
import id.bni.nara.module.assistant.repository.projection.EwalletDraftStateProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface EwalletTopupDraftRepository extends JpaRepository<EwalletTopupDraft, String> {

    @Query(value = """
            SELECT id AS id,
                   user_id AS userId,
                   ewallet_account_id AS ewalletAccountId,
                   source_account_id AS sourceAccountId,
                   intent_id AS intentId,
                   amount AS amount,
                   fee_amount AS feeAmount,
                   draft_state AS draftState
            FROM v_ewallet_draft_state
            WHERE token_hash = :tokenHash
            """, nativeQuery = true)
    Optional<EwalletDraftStateProjection> findDraftStateByTokenHash(@Param("tokenHash") String tokenHash);
}
