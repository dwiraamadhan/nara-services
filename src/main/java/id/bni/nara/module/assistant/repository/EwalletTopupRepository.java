package id.bni.nara.module.assistant.repository;

import id.bni.nara.module.assistant.model.entity.EwalletTopup;
import id.bni.nara.module.assistant.repository.projection.EwalletTopupReceiptProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface EwalletTopupRepository extends JpaRepository<EwalletTopup, String> {

    @Query("""
            SELECT et.refId AS refId,
                   et.amount AS amount,
                   et.feeAmount AS feeAmount,
                   et.totalAmount AS totalAmount,
                   et.createdAt AS createdAt,
                   ew.providerName AS providerName,
                   ew.phoneNumber AS phoneNumber,
                   a.productName AS productName,
                   a.accountNumber AS accountNumber,
                   a.effectiveBalance AS effectiveBalance
            FROM EwalletTopup et
            JOIN EwalletAccount ew ON ew.id = et.ewalletAccountId
            JOIN Account a ON a.id = et.sourceAccountId
            WHERE et.userId = :userId
              AND et.idempotencyKey = :idempotencyKey
            """)
    Optional<EwalletTopupReceiptProjection> findExecutedReceiptByUserIdAndIdempotencyKey(
            @Param("userId") String userId,
            @Param("idempotencyKey") String idempotencyKey
    );
}
