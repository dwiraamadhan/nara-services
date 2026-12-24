package id.bni.nara.module.transfers.repository;

import id.bni.nara.module.transfers.model.entity.Transfer;
import id.bni.nara.module.transfers.repository.projection.TransferReceiptProjection;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface TransferRepository extends JpaRepository<Transfer, String> {

    @Query("""
            SELECT COALESCE(SUM(t.amount), 0)
            FROM Transfer t
            WHERE t.sourceAccountId = :sourceAccountId
              AND t.status = :status
              AND t.createdAt >= :dayStart
              AND t.createdAt < :dayEnd
            """)
    BigDecimal sumSuccessfulAmountBySourceAccountAndPeriod(
            @Param("sourceAccountId") String sourceAccountId,
            @Param("status") String status,
            @Param("dayStart") OffsetDateTime dayStart,
            @Param("dayEnd") OffsetDateTime dayEnd
    );

    @Query("""
            SELECT t.refId AS refId,
                   t.amount AS amount,
                   t.feeAmount AS feeAmount,
                   t.totalAmount AS totalAmount,
                   t.createdAt AS createdAt,
                   td.destAccountHolderName AS destAccountHolderName,
                   td.destAccountNumber AS destAccountNumber,
                   b.shortName AS bankName,
                   a.productName AS productName,
                   a.accountNumber AS sourceAccountNumber,
                   a.effectiveBalance AS effectiveBalance
            FROM Transfer t
            JOIN TransferDraft td ON td.id = t.draftId
            JOIN Bank b ON b.bankCode = td.destBankCode
            JOIN Account a ON a.id = t.sourceAccountId
            WHERE t.userId = :userId AND t.idempotencyKey = :idempotencyKey
            """)
    Optional<TransferReceiptProjection> findExecutedReceiptByUserIdAndIdempotencyKey(
            @Param("userId") String userId,
            @Param("idempotencyKey") String idempotencyKey
    );

    @Query("""
            SELECT t.amount
            FROM Transfer t
            JOIN TransferDraft td ON td.id = t.draftId
            WHERE t.userId = :userId
              AND t.status = :status
              AND (
                  (:recipientId IS NOT NULL AND td.recipientId = :recipientId)
                  OR LOWER(td.destAccountHolderName) LIKE LOWER(CONCAT('%', :holderName, '%'))
              )
            ORDER BY t.createdAt DESC
            """)
    List<BigDecimal> findRecentSuccessfulTransferAmountsToRecipient(
            @Param("userId") String userId,
            @Param("status") String status,
            @Param("recipientId") String recipientId,
            @Param("holderName") String holderName,
            Pageable pageable
    );
}
