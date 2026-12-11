package id.bni.nara.module.transfers.repository;

import id.bni.nara.module.transfers.model.entity.Recipient;
import id.bni.nara.module.transfers.repository.projection.RecipientWithBankProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RecipientRepository extends JpaRepository<Recipient, String> {

    long countByUserIdAndIsSavedAndDeletedAtIsNull(String userId, Integer isSaved);

    Optional<Recipient> findByIdAndUserIdAndDeletedAtIsNull(String id, String userId);

    Optional<Recipient> findByUserIdAndBankCodeAndAccountNumberAndDeletedAtIsNull(
            String userId,
            String bankCode,
            String accountNumber
    );

    @Query("""
            SELECT r.id AS id,
                   r.aliasName AS aliasName,
                   r.accountHolderName AS accountHolderName,
                   r.bankCode AS bankCode,
                   b.shortName AS bankName,
                   r.accountNumber AS accountNumber,
                   r.isSaved AS isSaved,
                   r.isFavorite AS isFavorite,
                   r.lastTransferredAt AS lastTransferredAt
            FROM Recipient r
            JOIN Bank b ON b.bankCode = r.bankCode
            WHERE r.userId = :userId
              AND r.deletedAt IS NULL
              AND r.isSaved = 1
              AND (LOWER(COALESCE(r.aliasName, '')) LIKE :searchPattern
                   OR LOWER(r.accountHolderName) LIKE :searchPattern
                   OR r.accountNumber LIKE :searchPattern
                   OR LOWER(b.shortName) LIKE :searchPattern)
            ORDER BY r.isFavorite DESC, LOWER(COALESCE(r.aliasName, r.accountHolderName)) ASC
            """)
    List<RecipientWithBankProjection> findSavedRecipients(
            @Param("userId") String userId,
            @Param("searchPattern") String searchPattern
    );

    @Query("""
            SELECT r.id AS id,
                   r.aliasName AS aliasName,
                   r.accountHolderName AS accountHolderName,
                   r.bankCode AS bankCode,
                   b.shortName AS bankName,
                   r.accountNumber AS accountNumber,
                   r.isSaved AS isSaved,
                   r.isFavorite AS isFavorite,
                   r.lastTransferredAt AS lastTransferredAt
            FROM Recipient r
            JOIN Bank b ON b.bankCode = r.bankCode
            WHERE r.userId = :userId
              AND r.deletedAt IS NULL
              AND (LOWER(COALESCE(r.aliasName, '')) LIKE :searchPattern
                   OR LOWER(r.accountHolderName) LIKE :searchPattern
                   OR r.accountNumber LIKE :searchPattern
                   OR LOWER(b.shortName) LIKE :searchPattern)
            ORDER BY r.lastTransferredAt DESC NULLS LAST, r.createdAt DESC
            """)
    List<RecipientWithBankProjection> findRecentRecipients(
            @Param("userId") String userId,
            @Param("searchPattern") String searchPattern
    );

    @Query("""
            SELECT r
            FROM Recipient r
            WHERE r.userId = :userId
              AND r.deletedAt IS NULL
              AND (r.accountNumber = :proxy OR LOWER(COALESCE(r.aliasName, '')) = LOWER(:proxy))
            ORDER BY r.isSaved DESC, r.lastTransferredAt DESC NULLS LAST
            """)
    List<Recipient> findProxyMatches(
            @Param("userId") String userId,
            @Param("proxy") String proxy
    );

    @Query("""
            SELECT r.id AS id,
                   r.aliasName AS aliasName,
                   r.accountHolderName AS accountHolderName,
                   r.bankCode AS bankCode,
                   b.shortName AS bankName,
                   r.accountNumber AS accountNumber,
                   r.isSaved AS isSaved,
                   r.isFavorite AS isFavorite,
                   r.lastTransferredAt AS lastTransferredAt
            FROM Recipient r
            JOIN Bank b ON b.bankCode = r.bankCode
            WHERE r.id = :recipientId
              AND r.userId = :userId
              AND r.deletedAt IS NULL
            """)
    Optional<RecipientWithBankProjection> findRecipientWithBankByIdAndUserId(
            @Param("recipientId") String recipientId,
            @Param("userId") String userId
    );

    @Query("""
            SELECT r.id AS id,
                   r.aliasName AS aliasName,
                   r.accountHolderName AS accountHolderName,
                   r.bankCode AS bankCode,
                   b.shortName AS bankName,
                   r.accountNumber AS accountNumber,
                   r.isSaved AS isSaved,
                   r.isFavorite AS isFavorite,
                   r.lastTransferredAt AS lastTransferredAt
            FROM Recipient r
            JOIN Bank b ON b.bankCode = r.bankCode
            WHERE r.userId = :userId
              AND r.deletedAt IS NULL
              AND (LOWER(COALESCE(r.aliasName, '')) LIKE :searchPattern
                   OR LOWER(r.accountHolderName) LIKE :searchPattern)
            ORDER BY r.isSaved DESC, r.lastTransferredAt DESC NULLS LAST
            """)
    List<RecipientWithBankProjection> searchActiveRecipientsWithBank(
            @Param("userId") String userId,
            @Param("searchPattern") String searchPattern
    );
}
