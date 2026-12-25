package id.bni.nara.module.transactions.repository;

import id.bni.nara.module.transactions.model.entity.AccountLedgerEntry;
import id.bni.nara.module.transactions.repository.projection.CategorySpendTotalProjection;
import id.bni.nara.module.transactions.repository.projection.MutationAggregateProjection;
import id.bni.nara.module.transactions.repository.projection.MutationTransactionProjection;
import id.bni.nara.module.transactions.repository.projection.TransactionHistoryProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public interface AccountLedgerEntryRepository extends JpaRepository<AccountLedgerEntry, Long> {

    @Query(
            value = """
                    SELECT e.id AS ledgerEntryId,
                           e.accountId AS accountId,
                           e.entryType AS entryType,
                           e.merchantName AS merchantName,
                           e.description AS description,
                           e.amount AS amount,
                           e.status AS status,
                           e.createdAt AS createdAt,
                           COALESCE(
                               t.methodCode,
                               CASE WHEN e.ewalletTopupId IS NOT NULL THEN 'EWALLET_TOPUP' ELSE e.entryCode END
                           ) AS methodCode
                    FROM AccountLedgerEntry e
                    JOIN Account a ON a.id = e.accountId
                    LEFT JOIN Transfer t ON t.id = e.transferId
                    WHERE a.userId = :userId
                      AND (:filterBySources = false OR e.accountId IN :sourceIds)
                      AND (:filterByStatuses = false OR e.status IN :statuses)
                      AND (:filterByMethods = false OR UPPER(COALESCE(
                          t.methodCode,
                          CASE WHEN e.ewalletTopupId IS NOT NULL THEN 'EWALLET_TOPUP' ELSE e.entryCode END
                      )) IN :methodCodes)
                      AND (:filterByStart = false OR e.createdAt >= :startInclusive)
                      AND (:filterByEnd = false OR e.createdAt < :endExclusive)
                    ORDER BY e.createdAt DESC
                    """,
            countQuery = """
                    SELECT COUNT(e.id)
                    FROM AccountLedgerEntry e
                    JOIN Account a ON a.id = e.accountId
                    LEFT JOIN Transfer t ON t.id = e.transferId
                    WHERE a.userId = :userId
                      AND (:filterBySources = false OR e.accountId IN :sourceIds)
                      AND (:filterByStatuses = false OR e.status IN :statuses)
                      AND (:filterByMethods = false OR UPPER(COALESCE(
                          t.methodCode,
                          CASE WHEN e.ewalletTopupId IS NOT NULL THEN 'EWALLET_TOPUP' ELSE e.entryCode END
                      )) IN :methodCodes)
                      AND (:filterByStart = false OR e.createdAt >= :startInclusive)
                      AND (:filterByEnd = false OR e.createdAt < :endExclusive)
                    """
    )
    Page<TransactionHistoryProjection> findTransactionHistory(
            @Param("userId") String userId,
            @Param("filterBySources") boolean filterBySources,
            @Param("sourceIds") List<String> sourceIds,
            @Param("filterByStatuses") boolean filterByStatuses,
            @Param("statuses") List<String> statuses,
            @Param("filterByMethods") boolean filterByMethods,
            @Param("methodCodes") List<String> methodCodes,
            @Param("filterByStart") boolean filterByStart,
            @Param("startInclusive") OffsetDateTime startInclusive,
            @Param("filterByEnd") boolean filterByEnd,
            @Param("endExclusive") OffsetDateTime endExclusive,
            Pageable pageable
    );

    @Query(value = """
            SELECT MEDIAN(amount)
            FROM v_all_transactions
            WHERE user_id = :userId
              AND category_code = :categoryCode
              AND entry_type = :entryType
            """, nativeQuery = true)
    BigDecimal findMedianOutgoingTransferAmount(
            @Param("userId") String userId,
            @Param("categoryCode") String categoryCode,
            @Param("entryType") String entryType
    );

    @Query(value = """
            SELECT category_code AS categoryCode,
                   COALESCE(SUM(amount), 0) AS currentAmount
            FROM v_all_transactions
            WHERE user_id = :userId
              AND period_ym = :period
              AND entry_type = :entryType
            GROUP BY category_code
            """, nativeQuery = true)
    List<CategorySpendTotalProjection> findCategorySpendTotalsByPeriod(
            @Param("userId") String userId,
            @Param("period") String period,
            @Param("entryType") String entryType
    );

    /**
     * "Usual" monthly spend per category: total over [fromPeriod, toPeriod] divided by the number of months
     * in that window where the user had any spend (so a new user is not compared against empty months).
     * Reuses the currentAmount alias of CategorySpendTotalProjection for the average.
     */
    @Query(value = """
            SELECT category_code AS categoryCode,
                   ROUND(SUM(amount) / (
                       SELECT COUNT(DISTINCT m.period_ym)
                       FROM v_all_transactions m
                       WHERE m.user_id = :userId
                         AND m.entry_type = :entryType
                         AND m.period_ym BETWEEN :fromPeriod AND :toPeriod
                   ), 0) AS currentAmount
            FROM v_all_transactions
            WHERE user_id = :userId
              AND entry_type = :entryType
              AND period_ym BETWEEN :fromPeriod AND :toPeriod
            GROUP BY category_code
            """, nativeQuery = true)
    List<CategorySpendTotalProjection> findCategoryMonthlyAverageBetween(
            @Param("userId") String userId,
            @Param("fromPeriod") String fromPeriod,
            @Param("toPeriod") String toPeriod,
            @Param("entryType") String entryType
    );

    @Query(value = """
            SELECT COALESCE(SUM(amount), 0) AS totalAmount,
                   COUNT(*) AS transactionCount
            FROM v_all_transactions
            WHERE user_id = :userId
              AND entry_type = :entryType
              AND status <> :excludedStatus
              AND (
                  (:useDateRange = 1 AND created_at >= :startInclusive AND (:hasEndExclusive = 0 OR created_at < :endExclusive))
                  OR (:useDateRange = 0 AND period_ym = :period)
              )
              AND (:hasCategory = 0 OR category_code = :categoryCode)
              AND (:hasKeyword = 0 OR UPPER(COALESCE(merchant_name, '')) LIKE :keywordPattern OR UPPER(COALESCE(description, '')) LIKE :keywordPattern)
            """, nativeQuery = true)
    MutationAggregateProjection findMutationAggregate(
            @Param("userId") String userId,
            @Param("entryType") String entryType,
            @Param("excludedStatus") String excludedStatus,
            @Param("useDateRange") int useDateRange,
            @Param("period") String period,
            @Param("startInclusive") OffsetDateTime startInclusive,
            @Param("hasEndExclusive") int hasEndExclusive,
            @Param("endExclusive") OffsetDateTime endExclusive,
            @Param("hasCategory") int hasCategory,
            @Param("categoryCode") String categoryCode,
            @Param("hasKeyword") int hasKeyword,
            @Param("keywordPattern") String keywordPattern
    );

    @Query(value = """
            SELECT ledger_entry_id AS ledgerEntryId,
                   account_id AS accountId,
                   period_ym AS periodYm,
                   SYS_EXTRACT_UTC(created_at) AS createdAtUtc,
                   entry_type AS entryType,
                   category_code AS categoryCode,
                   merchant_name AS merchantName,
                   description AS description,
                   method_code AS methodCode,
                   status AS status,
                   amount AS amount
            FROM v_all_transactions
            WHERE user_id = :userId
              AND entry_type = :entryType
              AND (
                  (:useDateRange = 1 AND created_at >= :startInclusive AND (:hasEndExclusive = 0 OR created_at < :endExclusive))
                  OR (:useDateRange = 0 AND period_ym = :period)
              )
              AND (:hasCategory = 0 OR category_code = :categoryCode)
              AND (:hasKeyword = 0 OR UPPER(COALESCE(merchant_name, '')) LIKE :keywordPattern OR UPPER(COALESCE(description, '')) LIKE :keywordPattern)
            ORDER BY created_at DESC
            FETCH FIRST 5 ROWS ONLY
            """, nativeQuery = true)
    List<MutationTransactionProjection> findTop5MutationTransactions(
            @Param("userId") String userId,
            @Param("entryType") String entryType,
            @Param("useDateRange") int useDateRange,
            @Param("period") String period,
            @Param("startInclusive") OffsetDateTime startInclusive,
            @Param("hasEndExclusive") int hasEndExclusive,
            @Param("endExclusive") OffsetDateTime endExclusive,
            @Param("hasCategory") int hasCategory,
            @Param("categoryCode") String categoryCode,
            @Param("hasKeyword") int hasKeyword,
            @Param("keywordPattern") String keywordPattern
    );

    /** "potongan 14.900 ini apa": the newest transactions of exactly this amount. */
    @Query(value = """
            SELECT ledger_entry_id AS ledgerEntryId,
                   account_id AS accountId,
                   period_ym AS periodYm,
                   SYS_EXTRACT_UTC(created_at) AS createdAtUtc,
                   entry_type AS entryType,
                   category_code AS categoryCode,
                   merchant_name AS merchantName,
                   description AS description,
                   method_code AS methodCode,
                   status AS status,
                   amount AS amount
            FROM v_all_transactions
            WHERE user_id = :userId
              AND entry_type = :entryType
              AND amount = :amount
              AND created_at >= :startInclusive
            ORDER BY created_at DESC
            FETCH FIRST 5 ROWS ONLY
            """, nativeQuery = true)
    List<MutationTransactionProjection> findLatestTransactionsByAmount(
            @Param("userId") String userId,
            @Param("entryType") String entryType,
            @Param("amount") BigDecimal amount,
            @Param("startInclusive") OffsetDateTime startInclusive
    );
}
