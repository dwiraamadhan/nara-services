package id.bni.nara.module.gamification.service;

import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.gamification.repository.UserQuestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Service
public class QuestSyncService {

    private final UserQuestRepository userQuestRepository;

    public QuestSyncService(UserQuestRepository userQuestRepository) {
        this.userQuestRepository = userQuestRepository;
    }

    /**
     * Synchronizes Dual-Track Quest progress on successful transactions.
     * Enforces RSK-04: 0 Healthy XP is awarded from raw transaction nominal amount.
     */
    @Transactional
    public void syncQuestProgress(String userId, String categoryCode, long amount) {
        if (amount <= 0) {
            return;
        }
        OffsetDateTime now = WibTimeUtil.nowWib();
        userQuestRepository.addSpendToActiveSpendCapQuests(userId, categoryCode, BigDecimal.valueOf(amount), now);
        userQuestRepository.incrementActiveActionCountQuests(userId, categoryCode, now);
    }
}
