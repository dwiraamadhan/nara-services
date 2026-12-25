package id.bni.nara.module.assistant.service;

import id.bni.nara.common.util.CategoryMetaCatalog;
import id.bni.nara.common.util.IdrFormatter;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.assistant.mapper.AssistantMapper;
import id.bni.nara.module.assistant.model.constants.AssistantGamificationStatusEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantPolicyEnum;
import id.bni.nara.module.assistant.model.constants.AssistantReplyMessageEnum;
import id.bni.nara.module.assistant.model.dto.internal.MutationQueryFilter;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.model.dto.response.AssistantMutationQueryPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantQuestProgressPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantSpendingAnomalyPayload;
import id.bni.nara.module.assistant.model.dto.response.SpendingAnomalyItemDto;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedMutationCriteria;
import id.bni.nara.module.assistant.repository.CategoryMonthlyBaselineRepository;
import id.bni.nara.module.gamification.model.dto.response.BadgeItemDto;
import id.bni.nara.module.gamification.model.dto.response.QuestItemDto;
import id.bni.nara.module.gamification.model.dto.response.RewardsWalletDataDto;
import id.bni.nara.module.gamification.service.GamificationService;
import id.bni.nara.module.insights.model.dto.response.CategoryTransactionItemDto;
import id.bni.nara.module.privacy.service.PrivacyService;
import id.bni.nara.module.transactions.model.constants.LedgerEntryStatusEnum;
import id.bni.nara.module.transactions.model.constants.LedgerEntryTypeEnum;
import id.bni.nara.module.transactions.repository.AccountLedgerEntryRepository;
import id.bni.nara.module.transactions.repository.projection.CategorySpendTotalProjection;
import id.bni.nara.module.transactions.repository.projection.MutationAggregateProjection;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AssistantAnalyticsService {

    private static final BigDecimal PERCENT_MULTIPLIER = BigDecimal.valueOf(100);
    private static final int BASELINE_WINDOW_MONTHS = 4;
    private static final int PERCENTAGE_SCALE = 1;
    private static final Pattern COMPARISON_QUERY = Pattern.compile(
            "(?i)\\b(?:vs|versus|dibanding(?:kan)?|banding(?:in|kan)?|lebih\\s+(?:boros|besar|banyak|hemat|kecil)\\s+dari)\\b");
    private static final Pattern TOP_SPEND_QUERY = Pattern.compile(
            "(?i)\\b(?:terbesar|paling\\s+(?:besar|banyak|gede|nyedot|boros)|top\\s*3|pos\\s+terbesar)\\b");
    private static final Pattern QUEST_COACH_QUERY = Pattern.compile(
            "(?i)\\b(?:dekat\\s+selesai|paling\\s+dekat|kurang\\s+berapa\\s+xp|sisa\\s+xp|naik\\s+level|rekomendasi|siap\\s+(?:di)?klaim|klaim)\\b");

    private final AccountLedgerEntryRepository accountLedgerEntryRepository;
    private final CategoryMonthlyBaselineRepository categoryMonthlyBaselineRepository;
    private final PrivacyService privacyService;
    private final GamificationService gamificationService;
    private final AssistantMapper assistantMapper;

    public static boolean needsExtraMutationInsight(String rawMessage) {
        return rawMessage != null && !rawMessage.isBlank()
                && (COMPARISON_QUERY.matcher(rawMessage).find() || TOP_SPEND_QUERY.matcher(rawMessage).find()
                || Tier0IndonesianParser.isLastTimeQuestion(rawMessage));
    }

    @Transactional(readOnly = true)
    public AssistantChatResponse handleMutationQuery(
            String userId,
            String intentId,
            ParsedMutationCriteria criteria
    ) {
        return handleMutationQuery(userId, intentId, criteria, null);
    }

    @Transactional(readOnly = true)
    public AssistantChatResponse handleMutationQuery(
            String userId,
            String intentId,
            ParsedMutationCriteria criteria,
            String rawMessage
    ) {
        MutationQueryFilter filter = assistantMapper.toMutationQueryFilter(userId, criteria);
        if (criteria.exactAmount() != null) {
            return handleAmountLookup(intentId, criteria, filter);
        }

        MutationAggregateProjection aggregate = accountLedgerEntryRepository.findMutationAggregate(
                filter.userId(),
                filter.entryType(),
                LedgerEntryStatusEnum.FAILED.name(),
                filter.useDateRangeFlag(),
                filter.period(),
                filter.startInclusive(),
                filter.hasEndExclusiveFlag(),
                filter.endExclusive(),
                filter.hasCategoryFlag(),
                filter.categoryCode(),
                filter.hasKeywordFlag(),
                filter.keywordPattern()
        );
        long totalAmount = aggregate != null && aggregate.getTotalAmount() != null
                ? aggregate.getTotalAmount().longValue()
                : 0L;
        int transactionCount = aggregate != null && aggregate.getTransactionCount() != null
                ? Math.toIntExact(aggregate.getTransactionCount())
                : 0;

        List<CategoryTransactionItemDto> topTransactions = accountLedgerEntryRepository.findTop5MutationTransactions(
                        filter.userId(),
                        filter.entryType(),
                        filter.useDateRangeFlag(),
                        filter.period(),
                        filter.startInclusive(),
                        filter.hasEndExclusiveFlag(),
                        filter.endExclusive(),
                        filter.hasCategoryFlag(),
                        filter.categoryCode(),
                        filter.hasKeywordFlag(),
                        filter.keywordPattern()
                ).stream()
                .map(assistantMapper::toCategoryTransactionItemDto)
                .toList();

        StringBuilder reply = new StringBuilder(buildMutationReply(criteria, totalAmount, transactionCount));
        appendComparisonInsightIfRequested(reply, userId, criteria, filter, totalAmount, rawMessage);
        appendTopCategoriesInsightIfRequested(reply, userId, criteria, rawMessage);
        if (Tier0IndonesianParser.isLastTimeQuestion(rawMessage) && !topTransactions.isEmpty()) {
            CategoryTransactionItemDto newest = topTransactions.getFirst();
            reply.append(' ').append(AssistantReplyMessageEnum.ANALYTICS_LAST_TRANSACTION.format(
                    newest.dateLabel(), newest.subtitle(), IdrFormatter.formatIdr(newest.amount())));
        }

        AssistantMutationQueryPayload payload = assistantMapper.toMutationQueryPayload(
                criteria, totalAmount, transactionCount, topTransactions
        );
        return AssistantChatResponse.of(intentId, AssistantIntentTypeEnum.MUTATION_QUERY, reply.toString(), payload);
    }

    private AssistantChatResponse handleAmountLookup(
            String intentId, ParsedMutationCriteria criteria, MutationQueryFilter filter) {
        List<CategoryTransactionItemDto> matches = accountLedgerEntryRepository.findLatestTransactionsByAmount(
                        filter.userId(), filter.entryType(), BigDecimal.valueOf(criteria.exactAmount()), filter.startInclusive())
                .stream()
                .map(assistantMapper::toCategoryTransactionItemDto)
                .toList();
        String amount = IdrFormatter.formatIdr(criteria.exactAmount());
        String kind = criteria.categoryLabel().toLowerCase(Locale.ROOT);
        String reply = matches.isEmpty()
                ? AssistantReplyMessageEnum.ANALYTICS_AMOUNT_NOT_FOUND.format(kind, amount, criteria.periodLabel())
                : AssistantReplyMessageEnum.ANALYTICS_AMOUNT_FOUND.format(kind, amount, criteria.periodLabel(),
                        matches.stream().map(t -> t.dateLabel() + ", " + t.subtitle()).collect(Collectors.joining("; ")));
        if (!criteria.isIncomeQuery()) {
            reply += " " + AssistantReplyMessageEnum.ANALYTICS_UNRECOGNIZED_HINT.getTemplate();
        }
        long total = matches.stream().mapToLong(CategoryTransactionItemDto::amount).sum();
        return AssistantChatResponse.of(intentId, AssistantIntentTypeEnum.MUTATION_QUERY, reply,
                assistantMapper.toMutationQueryPayload(criteria, total, matches.size(), matches));
    }

    @Transactional(readOnly = true)
    public AssistantChatResponse handleSpendingAnomaly(String userId, String intentId) {
        if (!privacyService.isAnomalyAllowed(userId)) {
            return AssistantChatResponse.textOnly(
                    intentId,
                    AssistantIntentTypeEnum.GENERAL_HELP,
                    AssistantReplyMessageEnum.ANALYTICS_ANOMALY_PRIVACY_DISABLED.getTemplate()
            );
        }

        String period = WibTimeUtil.currentPeriodYm();
        List<CategorySpendTotalProjection> currentPeriodSpends =
                accountLedgerEntryRepository.findCategorySpendTotalsByPeriod(
                        userId, period, LedgerEntryTypeEnum.DEBIT.name()
                );

        Map<String, Long> baselinesByCategory = loadBaselinesByCategory(userId, period);
        long totalCurrentSpend = sumCurrentPeriodSpend(currentPeriodSpends);
        long totalBaselineSpend = baselinesByCategory.values().stream().mapToLong(Long::longValue).sum();

        List<SpendingAnomalyItemDto> categoryAnomalies = detectCategoryAnomalies(
                period, currentPeriodSpends, baselinesByCategory
        );
        double overallIncreasePercentage = calculateRoundedPercentage(
                totalCurrentSpend - totalBaselineSpend, totalBaselineSpend
        );
        List<QuestItemDto> suggestedQuests = loadSuggestedQuests(userId);

        String monthLabel = WibTimeUtil.formatMonthLabel(period);
        String reply = buildAnomalyReply(categoryAnomalies, monthLabel);
        AssistantSpendingAnomalyPayload payload = assistantMapper.toSpendingAnomalyPayload(
                monthLabel,
                totalCurrentSpend,
                totalBaselineSpend,
                overallIncreasePercentage,
                categoryAnomalies,
                suggestedQuests
        );
        return AssistantChatResponse.of(intentId, AssistantIntentTypeEnum.SPENDING_ANOMALY, reply, payload);
    }

    public static boolean needsQuestCoachHint(String rawMessage) {
        return rawMessage != null && !rawMessage.isBlank() && QUEST_COACH_QUERY.matcher(rawMessage).find();
    }

    @Transactional(readOnly = true)
    public AssistantChatResponse handleQuestProgress(String userId, String intentId) {
        return handleQuestProgress(userId, intentId, null);
    }

    @Transactional(readOnly = true)
    public AssistantChatResponse handleQuestProgress(String userId, String intentId, String rawMessage) {
        RewardsWalletDataDto rewardsWallet = gamificationService.getRewardsWallet(userId);
        int unlockedBadgeCount = (int) rewardsWallet.badges().stream()
                .filter(BadgeItemDto::unlocked)
                .count();
        int availableVoucherCount = (int) rewardsWallet.vouchers().stream()
                .filter(voucher -> AssistantGamificationStatusEnum.VOUCHER_AVAILABLE.matches(voucher.status()))
                .count();

        StringBuilder reply = new StringBuilder(AssistantReplyMessageEnum.ANALYTICS_QUEST_PROGRESS_SUMMARY.format(
                rewardsWallet.profile().level(),
                rewardsWallet.profile().xp(),
                unlockedBadgeCount,
                availableVoucherCount
        ));
        if (needsQuestCoachHint(rawMessage)) {
            appendQuestCoachHint(reply, rewardsWallet);
        }
        AssistantQuestProgressPayload payload = assistantMapper.toQuestProgressPayload(
                rewardsWallet.quests(), unlockedBadgeCount, availableVoucherCount
        );
        return AssistantChatResponse.of(intentId, AssistantIntentTypeEnum.QUEST_PROGRESS, reply.toString(), payload);
    }

    private void appendComparisonInsightIfRequested(
            StringBuilder reply,
            String userId,
            ParsedMutationCriteria criteria,
            MutationQueryFilter filter,
            long currentTotal,
            String rawMessage
    ) {
        if (rawMessage == null || criteria.hasDateRange() || criteria.isIncomeQuery()
                || criteria.period() == null || !COMPARISON_QUERY.matcher(rawMessage).find()) {
            return;
        }
        YearMonth prevMonth;
        try {
            prevMonth = YearMonth.parse(criteria.period()).minusMonths(1);
        } catch (Exception ex) {
            return;
        }
        MutationAggregateProjection prevAgg = accountLedgerEntryRepository.findMutationAggregate(
                userId,
                filter.entryType(),
                LedgerEntryStatusEnum.FAILED.name(),
                0,
                prevMonth.toString(),
                null,
                0,
                null,
                filter.hasCategoryFlag(),
                filter.categoryCode(),
                filter.hasKeywordFlag(),
                filter.keywordPattern()
        );
        long prevTotal = prevAgg != null && prevAgg.getTotalAmount() != null ? prevAgg.getTotalAmount().longValue() : 0L;
        String prevLabel = WibTimeUtil.formatMonthLabel(prevMonth.toString());
        if (prevTotal <= 0) {
            reply.append(String.format(" Belum ada catatan pembanding pada %s.", prevLabel));
            return;
        }
        long diff = currentTotal - prevTotal;
        double pct = calculateRoundedPercentage(Math.abs(diff), prevTotal);
        if (diff > 0) {
            reply.append(String.format(" Dibanding %s (%s), naik %s (+%.1f%%).",
                    prevLabel, IdrFormatter.formatIdr(prevTotal), IdrFormatter.formatIdr(diff), pct));
        } else if (diff < 0) {
            reply.append(String.format(" Dibanding %s (%s), lebih hemat %s (-%.1f%%)!",
                    prevLabel, IdrFormatter.formatIdr(prevTotal), IdrFormatter.formatIdr(Math.abs(diff)), pct));
        } else {
            reply.append(String.format(" Nominalnya sama persis dengan %s (%s).",
                    prevLabel, IdrFormatter.formatIdr(prevTotal)));
        }
    }

    private void appendTopCategoriesInsightIfRequested(
            StringBuilder reply,
            String userId,
            ParsedMutationCriteria criteria,
            String rawMessage
    ) {
        if (rawMessage == null || criteria.hasDateRange() || criteria.isIncomeQuery()
                || criteria.period() == null || !TOP_SPEND_QUERY.matcher(rawMessage).find()) {
            return;
        }
        List<CategorySpendTotalProjection> spends = accountLedgerEntryRepository.findCategorySpendTotalsByPeriod(
                userId, criteria.period(), LedgerEntryTypeEnum.DEBIT.name()
        );
        if (spends == null || spends.isEmpty()) {
            return;
        }
        String topList = spends.stream()
                .filter(s -> s.getCurrentAmount() != null && s.getCurrentAmount().longValue() > 0)
                .sorted(Comparator.comparingLong((CategorySpendTotalProjection s) -> s.getCurrentAmount().longValue()).reversed())
                .limit(3)
                .map(s -> CategoryMetaCatalog.get(s.getCategoryCode()).name() + " (" + IdrFormatter.formatIdr(s.getCurrentAmount().longValue()) + ")")
                .collect(Collectors.joining(", "));
        if (!topList.isEmpty()) {
            reply.append(" Pos pengeluaran terbesar: ").append(topList).append('.');
        }
    }

    private void appendQuestCoachHint(StringBuilder reply, RewardsWalletDataDto rewardsWallet) {
        int remainingXp = rewardsWallet.profile().nextLevelXp() - rewardsWallet.profile().xp();
        if (remainingXp > 0) {
            reply.append(String.format(" Tinggal %d XP lagi untuk naik ke Level %d.",
                    remainingXp, rewardsWallet.profile().level() + 1));
        }
        if (rewardsWallet.quests() == null || rewardsWallet.quests().isEmpty()) {
            return;
        }
        Optional<QuestItemDto> claimable = rewardsWallet.quests().stream()
                .filter(QuestItemDto::claimable)
                .findFirst();
        if (claimable.isPresent()) {
            reply.append(String.format(" Quest \"%s\" sudah siap diklaim sekarang!", claimable.get().title()));
            return;
        }
        rewardsWallet.quests().stream()
                .filter(q -> !AssistantGamificationStatusEnum.QUEST_CLAIMED.matches(q.status())
                        && !AssistantGamificationStatusEnum.QUEST_EXPIRED.matches(q.status()))
                .max(Comparator.comparingDouble(AssistantAnalyticsService::questCompletionRatio))
                .ifPresent(closest -> reply.append(String.format(" Quest paling dekat selesai: \"%s\".", closest.title())));
    }

    private static double questCompletionRatio(QuestItemDto quest) {
        if (quest.targetCount() != null && quest.targetCount() > 0 && quest.currentCount() != null) {
            return Math.min(1.0, (double) quest.currentCount() / quest.targetCount());
        }
        return quest.remainingDays() <= 0 ? 1.0 : 1.0 / (quest.remainingDays() + 1.0);
    }

    private String buildMutationReply(ParsedMutationCriteria criteria, long totalAmount, int transactionCount) {
        String formattedPeriod = formatPeriodPhrase(criteria.periodLabel());
        return transactionCount == 0
                ? AssistantReplyMessageEnum.ANALYTICS_MUTATION_EMPTY.format(criteria.categoryLabel(), formattedPeriod)
                : AssistantReplyMessageEnum.ANALYTICS_MUTATION_SUMMARY.format(
                        criteria.categoryLabel(), formattedPeriod, IdrFormatter.formatIdr(totalAmount), transactionCount
                );
    }

    private String formatPeriodPhrase(String periodLabel) {
        String normalizedLabel = periodLabel != null ? periodLabel : "";
        if (normalizedLabel.endsWith(AssistantReplyMessageEnum.ANALYTICS_PERIOD_LAST_SUFFIX.getTemplate())) {
            return AssistantReplyMessageEnum.ANALYTICS_PERIOD_IN_LAST.format(normalizedLabel);
        }
        return AssistantReplyMessageEnum.ANALYTICS_PERIOD_ON.format(normalizedLabel);
    }

    private long sumCurrentPeriodSpend(List<CategorySpendTotalProjection> currentPeriodSpends) {
        return currentPeriodSpends.stream()
                .mapToLong(categorySpend -> categorySpend.getCurrentAmount() != null
                        ? categorySpend.getCurrentAmount().longValue()
                        : 0L)
                .sum();
    }

    /**
     * Baseline = average monthly spend over the previous BASELINE_WINDOW_MONTHS months, computed live from the
     * ledger so it works for every user. Stored CATEGORY_MONTHLY_BASELINES rows only fill categories without history.
     */
    private Map<String, Long> loadBaselinesByCategory(String userId, String period) {
        YearMonth current = YearMonth.parse(period);
        Map<String, Long> baselines = new HashMap<>();
        accountLedgerEntryRepository.findCategoryMonthlyAverageBetween(
                userId,
                current.minusMonths(BASELINE_WINDOW_MONTHS).toString(),
                current.minusMonths(1).toString(),
                LedgerEntryTypeEnum.DEBIT.name()
        ).forEach(avg -> {
            if (avg.getCurrentAmount() != null) {
                baselines.put(avg.getCategoryCode(), avg.getCurrentAmount().longValue());
            }
        });
        categoryMonthlyBaselineRepository.findByUserId(userId).forEach(stored ->
                baselines.putIfAbsent(stored.getCategoryCode(), stored.getBaselineAvgAmount().longValue()));
        return baselines;
    }

    private List<SpendingAnomalyItemDto> detectCategoryAnomalies(
            String period,
            List<CategorySpendTotalProjection> currentPeriodSpends,
            Map<String, Long> baselinesByCategory
    ) {
        double anomalyThresholdPct = AssistantPolicyEnum.ANOMALY_THRESHOLD_PCT.getValue();
        int maxAnomalies = AssistantPolicyEnum.MAX_ANOMALY_ITEMS.asInt();

        return currentPeriodSpends.stream()
                .map(categorySpend -> toSpendingAnomalyIfExceeded(
                        period, categorySpend, baselinesByCategory, anomalyThresholdPct
                ))
                .flatMap(Optional::stream)
                .sorted(Comparator.comparingDouble(SpendingAnomalyItemDto::increasePercentage).reversed())
                .limit(maxAnomalies)
                .toList();
    }

    private Optional<SpendingAnomalyItemDto> toSpendingAnomalyIfExceeded(
            String period,
            CategorySpendTotalProjection categorySpend,
            Map<String, Long> baselinesByCategory,
            double anomalyThresholdPct
    ) {
        String categoryCode = categorySpend.getCategoryCode();
        long currentAmount = categorySpend.getCurrentAmount() != null
                ? categorySpend.getCurrentAmount().longValue()
                : 0L;
        long baselineAmount = baselinesByCategory.getOrDefault(categoryCode, 0L);
        if (baselineAmount <= 0) {
            return Optional.empty();
        }
        long spendIncreaseAmount = currentAmount - baselineAmount;
        double increasePercentage = calculateRoundedPercentage(spendIncreaseAmount, baselineAmount);
        if (increasePercentage < anomalyThresholdPct) {
            return Optional.empty();
        }
        return Optional.of(assistantMapper.toSpendingAnomalyItemDto(
                categoryCode,
                currentAmount,
                baselineAmount,
                spendIncreaseAmount,
                increasePercentage,
                period
        ));
    }

    private double calculateRoundedPercentage(long spendIncreaseAmount, long baselineAmount) {
        if (baselineAmount <= 0) {
            return 0.0;
        }
        return BigDecimal.valueOf(spendIncreaseAmount)
                .multiply(PERCENT_MULTIPLIER)
                .divide(BigDecimal.valueOf(baselineAmount), PERCENTAGE_SCALE, RoundingMode.HALF_UP)
                .doubleValue();
    }

    private List<QuestItemDto> loadSuggestedQuests(String userId) {
        int maxQuests = AssistantPolicyEnum.MAX_SUGGESTED_QUESTS.asInt();
        return gamificationService.loadQuests(userId).stream()
                .filter(quest -> !AssistantGamificationStatusEnum.QUEST_CLAIMED.matches(quest.status())
                        && !AssistantGamificationStatusEnum.QUEST_EXPIRED.matches(quest.status()))
                .limit(maxQuests)
                .toList();
    }

    private String buildAnomalyReply(List<SpendingAnomalyItemDto> anomalies, String monthLabel) {
        return anomalies.isEmpty()
                ? AssistantReplyMessageEnum.ANALYTICS_ANOMALY_CONTROLLED.format(monthLabel)
                : AssistantReplyMessageEnum.ANALYTICS_ANOMALY_DETECTED.format(anomalies.size(), monthLabel);
    }
}
