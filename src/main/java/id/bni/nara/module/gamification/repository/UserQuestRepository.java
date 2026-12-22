package id.bni.nara.module.gamification.repository;

import id.bni.nara.module.gamification.model.entity.UserQuest;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface UserQuestRepository extends JpaRepository<UserQuest, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT q FROM UserQuest q WHERE q.id = :id AND q.userId = :userId")
    Optional<UserQuest> findByIdAndUserIdForUpdate(@Param("id") String id, @Param("userId") String userId);

    List<UserQuest> findByUserIdOrderByCreatedAtAsc(String userId);

    /**
     * Bulk progress update for active SPEND_CAP quests. Intentionally no clearAutomatically:
     * callers (transfers / assistant top-up) hold other managed entities in the same transaction.
     * Quests past {@code expiresAt} no longer collect progress.
     */
    @Modifying
    @Query("""
            UPDATE UserQuest q
            SET q.currentSpend = q.currentSpend + :amount
            WHERE q.userId = :userId
              AND q.status = 'ACTIVE'
              AND q.questType = 'SPEND_CAP'
              AND (q.categoryCode = :categoryCode OR q.categoryCode = 'ALL')
              AND q.expiresAt > :now
            """)
    int addSpendToActiveSpendCapQuests(
            @Param("userId") String userId,
            @Param("categoryCode") String categoryCode,
            @Param("amount") BigDecimal amount,
            @Param("now") OffsetDateTime now
    );

    @Modifying
    @Query("""
            UPDATE UserQuest q
            SET q.currentCount = q.currentCount + 1,
                q.status = CASE
                    WHEN q.targetCount IS NOT NULL AND (q.currentCount + 1) >= q.targetCount THEN 'COMPLETED'
                    ELSE q.status
                END
            WHERE q.userId = :userId
              AND q.status = 'ACTIVE'
              AND q.questType = 'ACTION_COUNT'
              AND (q.categoryCode = :categoryCode OR q.categoryCode = 'ALL')
              AND q.expiresAt > :now
            """)
    int incrementActiveActionCountQuests(
            @Param("userId") String userId,
            @Param("categoryCode") String categoryCode,
            @Param("now") OffsetDateTime now
    );

    /**
     * Successful spending in the quest's category ({@code ALL} = every category except admin fees) within
     * [since, until). Used so a SPEND_CAP quest counts spending from the moment it was published, not only
     * from the moment the user accepted it.
     */
    @Query(value = """
            SELECT COALESCE(SUM(amount), 0)
            FROM v_all_transactions
            WHERE user_id = :userId
              AND entry_type = 'DEBIT'
              AND category_code <> 'FEE'
              AND (:categoryCode = 'ALL' OR category_code = :categoryCode)
              AND created_at >= :since
              AND created_at < :until
            """, nativeQuery = true)
    BigDecimal sumSpendInWindow(
            @Param("userId") String userId,
            @Param("categoryCode") String categoryCode,
            @Param("since") OffsetDateTime since,
            @Param("until") OffsetDateTime until
    );

    // ==================== Web Admin: quest templates ====================

    /** offered = every delivery of the template; active / claimed = current status counts. */
    @Query("""
            SELECT q.templateId AS templateId,
                   COUNT(q) AS offered,
                   SUM(CASE WHEN q.status = 'ACTIVE' THEN 1 ELSE 0 END) AS active,
                   SUM(CASE WHEN q.status = 'CLAIMED' THEN 1 ELSE 0 END) AS claimed
            FROM UserQuest q
            WHERE q.templateId IS NOT NULL
            GROUP BY q.templateId
            """)
    List<TemplateStats> statsByTemplate();

    @Query("""
            SELECT q.templateId AS templateId,
                   COUNT(q) AS offered,
                   SUM(CASE WHEN q.status = 'ACTIVE' THEN 1 ELSE 0 END) AS active,
                   SUM(CASE WHEN q.status = 'CLAIMED' THEN 1 ELSE 0 END) AS claimed
            FROM UserQuest q
            WHERE q.templateId = :templateId
            GROUP BY q.templateId
            """)
    Optional<TemplateStats> statsForTemplate(@Param("templateId") String templateId);

    /**
     * Delivers a template as an OFFERED quest to every ACTIVE customer who allows quest personalization
     * (no consent row = allowed) and has not received this template before. Returns the number of new rows.
     */
    @Modifying
    @Query(value = """
            INSERT INTO USER_QUESTS (id, user_id, template_id, quest_type, category_code, title, description,
                                     target_limit, current_spend, target_count, current_count, status,
                                     reward_badge_code, reward_voucher_title, reward_discount_amount, expires_at)
            SELECT 'q_' || LOWER(RAWTOHEX(SYS_GUID())), u.id, t.id, t.quest_type, :categoryCode, t.title, t.description,
                   t.target_limit, 0, t.target_count, 0, 'OFFERED',
                   t.reward_badge_code, t.reward_voucher_title, t.reward_discount_amount,
                   SYSTIMESTAMP + NUMTODSINTERVAL(t.duration_days, 'DAY')
            FROM QUEST_TEMPLATES t
            CROSS JOIN USERS u
            LEFT JOIN USER_PRIVACY_CONSENTS c ON c.user_id = u.id
            WHERE t.id = :templateId
              AND u.role = 'CUSTOMER' AND u.status = 'ACTIVE'
              AND COALESCE(c.allow_quest_personalization, 1) = 1
              AND NOT EXISTS (SELECT 1 FROM USER_QUESTS q WHERE q.template_id = t.id AND q.user_id = u.id)
            """, nativeQuery = true)
    int publishTemplateToEligibleCustomers(@Param("templateId") String templateId, @Param("categoryCode") String categoryCode);

    /** ACTIVE customers who turned off quest personalization. */
    @Query(value = """
            SELECT COUNT(*)
            FROM USERS u
            JOIN USER_PRIVACY_CONSENTS c ON c.user_id = u.id
            WHERE u.role = 'CUSTOMER' AND u.status = 'ACTIVE' AND c.allow_quest_personalization = 0
            """, nativeQuery = true)
    long countActiveCustomersOptedOutOfQuests();

    /** Eligible ACTIVE customers that already received the template earlier. */
    @Query(value = """
            SELECT COUNT(*)
            FROM USERS u
            LEFT JOIN USER_PRIVACY_CONSENTS c ON c.user_id = u.id
            WHERE u.role = 'CUSTOMER' AND u.status = 'ACTIVE'
              AND COALESCE(c.allow_quest_personalization, 1) = 1
              AND EXISTS (SELECT 1 FROM USER_QUESTS q WHERE q.template_id = :templateId AND q.user_id = u.id)
            """, nativeQuery = true)
    long countEligibleCustomersAlreadyReceived(@Param("templateId") String templateId);

    interface TemplateStats {
        String getTemplateId();

        Number getOffered();

        Number getActive();

        Number getClaimed();
    }
}
