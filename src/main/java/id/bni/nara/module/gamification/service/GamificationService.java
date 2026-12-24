package id.bni.nara.module.gamification.service;

import id.bni.nara.common.constants.ErrorCodeEnum;
import id.bni.nara.common.exception.error.BusinessException;
import id.bni.nara.common.util.CryptoHashUtil;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.gamification.model.dto.response.AssistantRpgProfileDto;
import id.bni.nara.module.gamification.model.dto.response.BadgeItemDto;
import id.bni.nara.module.gamification.model.dto.response.FinancialClassDto;
import id.bni.nara.module.gamification.model.dto.response.QuestItemDto;
import id.bni.nara.module.gamification.model.dto.response.RewardsWalletDataDto;
import id.bni.nara.module.gamification.model.dto.response.VoucherItemDto;
import id.bni.nara.module.gamification.model.entity.RpgProfile;
import id.bni.nara.module.gamification.model.entity.UserBadge;
import id.bni.nara.module.gamification.model.entity.UserQuest;
import id.bni.nara.module.gamification.model.entity.UserVoucher;
import id.bni.nara.module.gamification.repository.RpgProfileRepository;
import id.bni.nara.module.gamification.repository.UserBadgeRepository;
import id.bni.nara.module.gamification.repository.UserQuestRepository;
import id.bni.nara.module.gamification.repository.UserVoucherRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class GamificationService {

    private static final int QUEST_CLAIM_XP = 150;
    private static final int BADGE_UNLOCK_XP = 25;
    private static final String DEFAULT_BADGE_TITLE = "Lencana Spesial";
    private static final String SPEND_CAP = "SPEND_CAP";
    /** Shown to the app only; the DB status CHECK has no EXPIRED, so it is derived from expires_at on read. */
    private static final String EXPIRED = "EXPIRED";

    private final UserQuestRepository userQuestRepository;
    private final UserBadgeRepository userBadgeRepository;
    private final UserVoucherRepository userVoucherRepository;
    private final RpgProfileRepository rpgProfileRepository;
    private final ObjectMapper objectMapper;

    public GamificationService(
            UserQuestRepository userQuestRepository,
            UserBadgeRepository userBadgeRepository,
            UserVoucherRepository userVoucherRepository,
            RpgProfileRepository rpgProfileRepository,
            ObjectMapper objectMapper
    ) {
        this.userQuestRepository = userQuestRepository;
        this.userBadgeRepository = userBadgeRepository;
        this.userVoucherRepository = userVoucherRepository;
        this.rpgProfileRepository = rpgProfileRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public RewardsWalletDataDto getRewardsWallet(String userId) {
        AssistantRpgProfileDto profile = loadProfile(userId);
        List<QuestItemDto> quests = loadQuests(userId);
        List<BadgeItemDto> badges = loadBadges(userId);
        List<VoucherItemDto> vouchers = loadVouchers(userId);
        return new RewardsWalletDataDto(profile, quests, badges, vouchers);
    }

    @Transactional
    public QuestItemDto acceptQuest(String userId, String questId) {
        UserQuest quest = findQuestForUpdate(userId, questId);
        if ("OFFERED".equals(quest.getStatus())) {
            OffsetDateTime now = WibTimeUtil.nowWib();
            if (isExpired(quest, now)) {
                throw new BusinessException(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCodeEnum.VALIDATION_ERROR,
                        "Quest ini sudah berakhir dan tidak bisa diterima lagi.");
            }
            quest.setStatus("ACTIVE");
            if (SPEND_CAP.equals(quest.getQuestType())) {
                refreshSpendFromLedger(userId, quest, now);
            }
        }
        return loadQuests(userId).stream()
                .filter(q -> q.id().equals(questId))
                .findFirst()
                .orElseThrow();
    }

    @Transactional
    public RewardsWalletDataDto claimQuestReward(String userId, String questId) {
        UserQuest quest = findQuestForUpdate(userId, questId);

        String status = quest.getStatus();
        if ("CLAIMED".equals(status)) {
            throw new BusinessException(ErrorCodeEnum.DUPLICATE_TRANSACTION, "Hadiah quest ini sudah pernah diklaim.");
        }
        if ("OFFERED".equals(status)) {
            throw new BusinessException(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCodeEnum.VALIDATION_ERROR,
                    "Terima quest terlebih dahulu sebelum mengklaim hadiah.");
        }

        OffsetDateTime now = WibTimeUtil.nowWib();
        if (SPEND_CAP.equals(quest.getQuestType()) && isExpired(quest, now)) {
            // The cap is judged on the whole period, so recount it from the ledger before paying out.
            refreshSpendFromLedger(userId, quest, quest.getExpiresAt());
        }
        String rejection = claimRejection(quest, now);
        if (rejection != null) {
            throw new BusinessException(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCodeEnum.VALIDATION_ERROR, rejection);
        }

        quest.setStatus("CLAIMED");
        quest.setClaimedAt(now);

        int xpGain = QUEST_CLAIM_XP;
        String rewardBadgeCode = quest.getRewardBadgeCode();
        if (rewardBadgeCode != null && !rewardBadgeCode.isBlank()) {
            UserBadge badge = userBadgeRepository.findByUserIdAndBadgeCodeForUpdate(userId, rewardBadgeCode)
                    .orElse(null);
            if (badge != null && !badge.isUnlockedBadge()) {
                badge.setProgressCurrent(badge.getProgressTarget());
                badge.setIsUnlocked(1);
                badge.setUnlockedAt(now);
                xpGain += BADGE_UNLOCK_XP;
            }
        }

        awardHealthyXp(userId, xpGain, now);

        UserVoucher voucher = new UserVoucher();
        voucher.setId("vch_" + CryptoHashUtil.newUuid().substring(0, 8));
        voucher.setUserId(userId);
        voucher.setSourceQuestId(questId);
        voucher.setTitle(quest.getRewardVoucherTitle());
        voucher.setMerchantScope("Tenant Partner BNI & QRIS");
        voucher.setDiscountAmount(quest.getRewardDiscountAmount());
        voucher.setStatus("AVAILABLE");
        voucher.setExpiresAt(now.plusDays(30));
        voucher.setCreatedAt(now);
        try {
            // Flush now so a unique-constraint violation surfaces here, not at commit.
            userVoucherRepository.saveAndFlush(voucher);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(ErrorCodeEnum.DUPLICATE_TRANSACTION, "Voucher quest sudah pernah diterbitkan.");
        }

        return getRewardsWallet(userId);
    }

    @Transactional
    public VoucherItemDto redeemVoucher(String userId, String voucherId) {
        UserVoucher voucher = userVoucherRepository.findByIdAndUserIdForUpdate(voucherId, userId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, ErrorCodeEnum.RECIPIENT_NOT_FOUND, "Voucher tidak ditemukan."));
        if ("USED".equals(voucher.getStatus())) {
            throw new BusinessException(ErrorCodeEnum.DUPLICATE_TRANSACTION, "Voucher ini sudah pernah digunakan.");
        }
        OffsetDateTime now = WibTimeUtil.nowWib();
        if (voucher.getExpiresAt() != null && !now.isBefore(voucher.getExpiresAt())) {
            throw new BusinessException(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCodeEnum.VALIDATION_ERROR,
                    "Voucher ini sudah kedaluwarsa.");
        }
        voucher.setStatus("USED");
        voucher.setUsedAt(now);
        return toVoucherDto(voucher);
    }

    @Transactional
    public RewardsWalletDataDto updatePinnedBadges(String userId, List<String> pinnedBadgeIds) {
        List<String> requested = pinnedBadgeIds == null ? List.of() : pinnedBadgeIds;
        if (requested.size() > 3) {
            throw new BusinessException(ErrorCodeEnum.VALIDATION_ERROR, "Maksimal hanya 3 badge yang dapat dipajang di Beranda.");
        }
        List<String> unlockedIds = userBadgeRepository.findUnlockedIdsByUserId(userId);
        for (String id : requested) {
            if (!unlockedIds.contains(id)) {
                throw new BusinessException(ErrorCodeEnum.VALIDATION_ERROR,
                        "Hanya badge yang sudah terbuka milikmu yang boleh dipajang: " + id);
            }
        }
        String json = objectMapper.writeValueAsString(requested);
        rpgProfileRepository.findById(userId).ifPresent(profile -> {
            profile.setPinnedBadgeIdsJson(json);
            profile.setUpdatedAt(WibTimeUtil.nowWib());
        });
        return getRewardsWallet(userId);
    }

    public List<QuestItemDto> loadQuests(String userId) {
        OffsetDateTime now = WibTimeUtil.nowWib();
        Map<String, String> badgeTitleByCode = new HashMap<>();
        for (UserBadge badge : userBadgeRepository.findAllByUserIdOrdered(userId)) {
            badgeTitleByCode.put(badge.getBadgeCode(), badge.getTitle());
        }
        return userQuestRepository.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .map(quest -> {
                    OffsetDateTime exp = quest.getExpiresAt();
                    int remDays = exp != null ? (int) Math.max(0, ChronoUnit.DAYS.between(now, exp)) : 0;
                    String badgeTitle = quest.getRewardBadgeCode() != null
                            ? badgeTitleByCode.getOrDefault(quest.getRewardBadgeCode(), DEFAULT_BADGE_TITLE)
                            : DEFAULT_BADGE_TITLE;
                    boolean claimable = ("ACTIVE".equals(quest.getStatus()) || "COMPLETED".equals(quest.getStatus()))
                            && claimRejection(quest, now) == null;
                    String status = !claimable && !"CLAIMED".equals(quest.getStatus()) && isExpired(quest, now)
                            ? EXPIRED
                            : quest.getStatus();
                    return new QuestItemDto(
                            quest.getId(),
                            quest.getCategoryCode(),
                            quest.getTitle(),
                            quest.getDescription() != null ? quest.getDescription() : quest.getTitle(),
                            toLong(quest.getTargetLimit()),
                            toLong(quest.getCurrentSpend()),
                            remDays,
                            badgeTitle,
                            quest.getRewardVoucherTitle(),
                            toLong(quest.getRewardDiscountAmount()),
                            status,
                            quest.getQuestType(),
                            quest.getTargetCount(),
                            quest.getCurrentCount() != null ? quest.getCurrentCount() : 0,
                            claimable
                    );
                })
                .toList();
    }

    /**
     * Why an accepted quest cannot be claimed yet, or null when it can. SPEND_CAP pays out only once its period
     * is over (otherwise "accept, then claim at Rp0" would win every time); ACTION_COUNT pays out once the
     * target is reached, even after expiry, because progress stops counting at expiry.
     */
    private static String claimRejection(UserQuest quest, OffsetDateTime now) {
        if (SPEND_CAP.equals(quest.getQuestType())) {
            if (!isExpired(quest, now)) {
                return "Quest hemat baru bisa diklaim setelah periodenya berakhir ("
                        + WibTimeUtil.formatShortDate(quest.getExpiresAt()) + ").";
            }
            if (toLong(quest.getCurrentSpend()) > toLong(quest.getTargetLimit())) {
                return "Pengeluaran sudah melebihi batas hemat quest ini.";
            }
            return null;
        }
        int targetCount = toInt(quest.getTargetCount());
        int currentCount = toInt(quest.getCurrentCount());
        return currentCount < targetCount
                ? "Progres aktivitas belum mencapai target (" + currentCount + "/" + targetCount + ")."
                : null;
    }

    private static boolean isExpired(UserQuest quest, OffsetDateTime now) {
        return quest.getExpiresAt() != null && !now.isBefore(quest.getExpiresAt());
    }

    /**
     * Counts spending since the quest was published, so accepting late (with Rp0 tracked) cannot dodge the cap.
     * Never lowers the stored value: progress already collected by {@link QuestSyncService} stays.
     */
    private void refreshSpendFromLedger(String userId, UserQuest quest, OffsetDateTime until) {
        if (quest.getCreatedAt() == null || until == null) {
            return;
        }
        BigDecimal ledgerSpend = userQuestRepository.sumSpendInWindow(
                userId, quest.getCategoryCode(), quest.getCreatedAt(), until);
        BigDecimal stored = quest.getCurrentSpend() == null ? BigDecimal.ZERO : quest.getCurrentSpend();
        if (ledgerSpend != null && ledgerSpend.compareTo(stored) > 0) {
            quest.setCurrentSpend(ledgerSpend);
        }
    }

    private UserQuest findQuestForUpdate(String userId, String questId) {
        return userQuestRepository.findByIdAndUserIdForUpdate(questId, userId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, ErrorCodeEnum.RECIPIENT_NOT_FOUND, "Quest tidak ditemukan."));
    }

    private void awardHealthyXp(String userId, int xpDelta, OffsetDateTime now) {
        RpgProfile profile = rpgProfileRepository.findByUserIdForUpdate(userId).orElse(null);
        if (profile == null) {
            return;
        }
        int level = toInt(profile.getRpgLevel());
        int xp = toInt(profile.getXp()) + xpDelta;
        int nextLevelXp = toInt(profile.getNextLevelXp());

        while (xp >= nextLevelXp) {
            xp -= nextLevelXp;
            level += 1;
            nextLevelXp += 150;
        }

        profile.setRpgLevel(level);
        profile.setXp(xp);
        profile.setNextLevelXp(nextLevelXp);
        profile.setUpdatedAt(now);
    }

    private AssistantRpgProfileDto loadProfile(String userId) {
        RpgProfile profile = rpgProfileRepository.findById(userId).orElse(null);
        if (profile == null) {
            return new AssistantRpgProfileDto(1, 0, 200, 0, List.of(),
                    new FinancialClassDto("THE_STRATEGIST", "The Strategist",
                            "Aktif menjaga keseimbangan transaksi harian dan menyisihkan aset."));
        }
        List<String> pinned = List.of();
        if (profile.getPinnedBadgeIdsJson() != null) {
            try {
                pinned = objectMapper.readValue(profile.getPinnedBadgeIdsJson(), new TypeReference<>() {});
            } catch (Exception ignored) {
                pinned = List.of();
            }
        }
        return new AssistantRpgProfileDto(
                toInt(profile.getRpgLevel()),
                toInt(profile.getXp()),
                toInt(profile.getNextLevelXp()),
                toInt(profile.getStreakDays()),
                pinned,
                financialClassMeta(String.valueOf(profile.getFinancialClassCode()))
        );
    }

    private List<BadgeItemDto> loadBadges(String userId) {
        return userBadgeRepository.findAllByUserIdOrdered(userId).stream()
                .map(b -> new BadgeItemDto(
                        b.getId(),
                        b.getTitle(),
                        b.getDescription() != null ? b.getDescription() : "",
                        b.getIconKey(),
                        b.getTier(),
                        b.getCategory(),
                        toInt(b.getProgressCurrent()),
                        toInt(b.getProgressTarget()),
                        b.isUnlockedBadge(),
                        b.getUnlockedAt() != null ? WibTimeUtil.formatShortDate(b.getUnlockedAt()) : null
                ))
                .toList();
    }

    private List<VoucherItemDto> loadVouchers(String userId) {
        return userVoucherRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(this::toVoucherDto)
                .toList();
    }

    private VoucherItemDto toVoucherDto(UserVoucher v) {
        OffsetDateTime exp = v.getExpiresAt();
        boolean expired = "AVAILABLE".equals(v.getStatus()) && exp != null && !WibTimeUtil.nowWib().isBefore(exp);
        return new VoucherItemDto(
                v.getId(),
                v.getTitle(),
                v.getMerchantScope(),
                toLong(v.getDiscountAmount()),
                exp != null ? (expired ? "Kedaluwarsa " : "Berlaku s.d. ") + WibTimeUtil.formatShortDate(exp) : "Berlaku",
                expired ? EXPIRED : v.getStatus()
        );
    }

    private FinancialClassDto financialClassMeta(String code) {
        return switch (code) {
            case "THE_SAVER" -> new FinancialClassDto(code, "The Saver", "Konsisten menahan jajan harian dan menjaga batas hemat.");
            default -> new FinancialClassDto("THE_STRATEGIST", "The Strategist",
                    "Aktif menjaga keseimbangan transaksi harian dan menyisihkan aset Dana Pensiun.");
        };
    }

    private static long toLong(BigDecimal val) {
        return val == null ? 0L : val.longValue();
    }

    private static int toInt(Integer val) {
        return val == null ? 0 : val;
    }
}
