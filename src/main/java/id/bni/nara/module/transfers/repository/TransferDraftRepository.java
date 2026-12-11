package id.bni.nara.module.transfers.repository;

import id.bni.nara.module.transfers.model.entity.TransferDraft;
import id.bni.nara.module.transfers.repository.projection.ActiveSessionDraftProjection;
import id.bni.nara.module.transfers.repository.projection.TransferDraftStateProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TransferDraftRepository extends JpaRepository<TransferDraft, String> {

    @Query(value = """
            SELECT d.id AS id,
                   d.user_id AS userId,
                   d.recipient_id AS recipientId,
                   d.source_account_id AS sourceAccountId,
                   d.dest_bank_code AS destBankCode,
                   d.dest_account_number AS destAccountNumber,
                   d.dest_account_holder_name AS destAccountHolderName,
                   d.amount AS amount,
                   d.draft_state AS draftState,
                   b.short_name AS bankName,
                   b.is_home_bank AS isHomeBank
            FROM v_transfer_draft_state d
            JOIN BANKS b ON b.bank_code = d.dest_bank_code
            WHERE d.token_hash = :tokenHash
            """, nativeQuery = true)
    Optional<TransferDraftStateProjection> findDraftStateByTokenHash(@Param("tokenHash") String tokenHash);

    @Query(value = """
            SELECT v.id AS id,
                   v.intent_id AS intentId,
                   v.recipient_id AS recipientId,
                   v.source_account_id AS sourceAccountId,
                   v.amount AS amount,
                   v.dest_account_holder_name AS destAccountHolderName
            FROM v_transfer_draft_state v
            JOIN ASSISTANT_INTENT_LOGS l ON l.id = v.intent_id
            WHERE v.user_id = :userId
              AND l.user_id = :userId
              AND l.session_id = :sessionId
              AND v.draft_state = 'ACTIVE'
              AND v.recipient_id IS NOT NULL
            ORDER BY v.created_at DESC
            FETCH FIRST 1 ROWS ONLY
            """, nativeQuery = true)
    Optional<ActiveSessionDraftProjection> findLatestActiveSessionDraft(
            @Param("userId") String userId,
            @Param("sessionId") String sessionId
    );

    @Modifying
    @Query(value = """
            UPDATE TRANSFER_DRAFTS d
            SET d.cancelled_at = SYSTIMESTAMP
            WHERE d.user_id = :userId
              AND d.cancelled_at IS NULL
              AND d.expires_at > SYSTIMESTAMP
              AND d.intent_id IN (
                  SELECT l.id FROM ASSISTANT_INTENT_LOGS l WHERE l.user_id = :userId AND l.session_id = :sessionId
              )
              AND NOT EXISTS (SELECT 1 FROM TRANSFERS t WHERE t.draft_id = d.id)
            """, nativeQuery = true)
    int cancelActiveSessionDrafts(
            @Param("userId") String userId,
            @Param("sessionId") String sessionId
    );

    @Modifying
    @Query(value = """
            UPDATE TRANSFER_DRAFTS d
            SET d.cancelled_at = SYSTIMESTAMP
            WHERE d.user_id = :userId
              AND d.cancelled_at IS NULL
              AND d.expires_at > SYSTIMESTAMP
              AND (d.intent_id IS NULL OR d.intent_id <> :keepIntentId)
              AND d.intent_id IN (
                  SELECT l.id FROM ASSISTANT_INTENT_LOGS l WHERE l.user_id = :userId AND l.session_id = :sessionId
              )
              AND NOT EXISTS (SELECT 1 FROM TRANSFERS t WHERE t.draft_id = d.id)
            """, nativeQuery = true)
    int cancelOtherActiveSessionDrafts(
            @Param("userId") String userId,
            @Param("sessionId") String sessionId,
            @Param("keepIntentId") String keepIntentId
    );
}
