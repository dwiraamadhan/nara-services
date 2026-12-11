package id.bni.nara.module.assistant.repository;

import id.bni.nara.module.assistant.model.entity.AssistantIntentLog;
import id.bni.nara.module.assistant.repository.projection.LatestSessionIntentProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AssistantIntentLogRepository extends JpaRepository<AssistantIntentLog, String> {

    @Query(value = """
            SELECT id AS id,
                   outcome_code AS outcomeCode,
                   extracted_alias AS extractedAlias,
                   extracted_amount AS extractedAmount,
                   candidates_json AS candidatesJson,
                   CASE WHEN created_at > SYSTIMESTAMP - INTERVAL '5' MINUTE THEN 1 ELSE 0 END AS fresh
            FROM ASSISTANT_INTENT_LOGS
            WHERE user_id = :userId
              AND session_id = :sessionId
            ORDER BY created_at DESC
            FETCH FIRST 1 ROWS ONLY
            """, nativeQuery = true)
    Optional<LatestSessionIntentProjection> findLatestByUserIdAndSessionId(
            @Param("userId") String userId,
            @Param("sessionId") String sessionId
    );
}
