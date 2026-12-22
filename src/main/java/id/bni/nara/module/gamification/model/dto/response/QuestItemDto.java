package id.bni.nara.module.gamification.model.dto.response;

public record QuestItemDto(
        String id,
        String categoryCode,
        String title,
        String description,
        long targetLimit,
        long currentSpend,
        int remainingDays,
        String rewardBadgeTitle,
        String rewardVoucherTitle,
        long rewardDiscountAmount,
        String status,
        String questType,
        Integer targetCount,
        Integer currentCount,
        /** True when "Klaim" would succeed now; the app shows the claim button from this, not its own rules. */
        boolean claimable
) {
}
