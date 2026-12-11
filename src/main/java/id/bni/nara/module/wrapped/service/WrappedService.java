package id.bni.nara.module.wrapped.service;

import id.bni.nara.common.constants.ErrorCodeEnum;
import id.bni.nara.common.exception.error.BusinessException;
import id.bni.nara.common.util.CryptoHashUtil;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.gamification.model.dto.response.RewardsWalletDataDto;
import id.bni.nara.module.gamification.service.GamificationService;
import id.bni.nara.module.privacy.service.PrivacyService;
import id.bni.nara.module.wrapped.mapper.WrappedMapper;
import id.bni.nara.module.wrapped.model.Tally;
import id.bni.nara.module.wrapped.model.constants.PeakHourBucketEnum;
import id.bni.nara.module.wrapped.model.dto.response.PeakHourPatternDto;
import id.bni.nara.module.wrapped.model.dto.response.TopCategoryDto;
import id.bni.nara.module.wrapped.model.dto.response.TopMerchantDto;
import id.bni.nara.module.wrapped.model.dto.response.TopPartnerDto;
import id.bni.nara.module.wrapped.model.dto.response.WondrWrappedDataDto;
import id.bni.nara.module.wrapped.repository.WrappedSnapshotRepository;
import id.bni.nara.module.wrapped.repository.WrappedTransactionRepository;
import id.bni.nara.module.wrapped.repository.WrappedTransactionRepository.TransactionRow;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class WrappedService {

    private static final String DEBIT = "DEBIT";
    private static final String FEE_CATEGORY = "FEE";
    private static final String OUTGOING_TRANSFER_CATEGORY = "OUTGOING_TRANSFER";

    /** Most visits first, then highest total. */
    private static final Comparator<Map.Entry<String, Tally>> BY_COUNT_THEN_SUM =
            Comparator.<Map.Entry<String, Tally>>comparingInt(e -> e.getValue().getCount())
                    .thenComparingLong(e -> e.getValue().getSum());

    private final WrappedTransactionRepository transactionRepository;
    private final WrappedSnapshotRepository snapshotRepository;
    private final WrappedMapper wrappedMapper;
    private final PrivacyService privacyService;
    private final GamificationService gamificationService;
    private final ObjectMapper objectMapper;

    /**
     * Whether the AI Privacy Vault "wrapped analytics" consent blocks Wrapped. Off while the vault is
     * hidden in the app, so every user can open Wrapped. Field-injected to keep the constructor as is.
     */
    @Value("${nara.privacy.wrapped-consent-gate:false}")
    private boolean wrappedConsentGate;

    /** Closed (past) months are served from WRAPPED_MONTHLY_SNAPSHOTS; the current month is always recomputed. */
    @Transactional
    public WondrWrappedDataDto getWrapped(String userId, String periodParam) {
        if (wrappedConsentGate && !privacyService.isWrappedAllowed(userId)) {
            throw new BusinessException(ErrorCodeEnum.FORBIDDEN,
                    "Fitur wondr Wrapped dinonaktifkan di AI Privacy Vault. Aktifkan izin analitik untuk membukanya.");
        }

        String currentPeriod = WibTimeUtil.currentPeriodYm();
        String period = (periodParam == null || periodParam.isBlank()) ? currentPeriod : periodParam.trim();
        YearMonth.parse(period);
        boolean isClosedPastMonth = period.compareTo(currentPeriod) < 0;

        if (isClosedPastMonth) {
            Optional<WondrWrappedDataDto> cached = readSnapshot(userId, period);
            if (cached.isPresent()) {
                return cached.get();
            }
        }

        WondrWrappedDataDto computed = compute(userId, period);
        if (isClosedPastMonth) {
            writeSnapshot(userId, period, computed);
        }
        return computed;
    }

    private WondrWrappedDataDto compute(String userId, String period) {
        List<TransactionRow> txs = transactionRepository.findByPeriod(userId, period);

        Set<String> activeDays = new HashSet<>();
        Map<PeakHourBucketEnum, Integer> hourBuckets = new EnumMap<>(PeakHourBucketEnum.class);
        Map<String, Tally> categories = new HashMap<>();
        Map<String, Tally> merchants = new HashMap<>();
        Map<String, Tally> partners = new HashMap<>();
        long totalExpense = 0L;

        for (TransactionRow tx : txs) {
            OffsetDateTime wibDt = toWib(tx.createdAt());
            activeDays.add(wibDt.toLocalDate().toString());
            hourBuckets.merge(PeakHourBucketEnum.fromHour(wibDt.getHour()), 1, Integer::sum);

            if (!DEBIT.equals(tx.entryType())) {
                continue;
            }
            String category = String.valueOf(tx.categoryCode());
            String merchant = tx.merchantName();
            totalExpense += tx.amount();
            categories.computeIfAbsent(category, k -> new Tally(null)).add(tx.amount());

            if (merchant != null && !merchant.isBlank() && !FEE_CATEGORY.equals(category)) {
                merchants.computeIfAbsent(merchant, k -> new Tally(category)).add(tx.amount());
            }
            if (OUTGOING_TRANSFER_CATEGORY.equals(category) && merchant != null) {
                String partnerName = tx.counterpartyName() != null ? tx.counterpartyName() : merchant;
                String partnerBank = tx.counterpartyBank() != null ? tx.counterpartyBank() : WrappedMapper.DEFAULT_PARTNER_BANK;
                partners.computeIfAbsent(partnerName, k -> new Tally(partnerBank)).add(tx.amount());
            }
        }

        final long expense = totalExpense;
        TopCategoryDto topCategory = categories.entrySet().stream()
                .max(Comparator.comparingLong(e -> e.getValue().getSum()))
                .map(e -> wrappedMapper.toTopCategoryDto(e.getKey(), e.getValue(), expense))
                .orElseGet(wrappedMapper::emptyTopCategory);

        TopMerchantDto topMerchant = merchants.entrySet().stream()
                .max(BY_COUNT_THEN_SUM)
                .map(e -> wrappedMapper.toTopMerchantDto(e.getKey(), e.getValue()))
                .orElseGet(wrappedMapper::emptyTopMerchant);

        TopPartnerDto topPartner = partners.entrySet().stream()
                .max(BY_COUNT_THEN_SUM)
                .map(e -> wrappedMapper.toTopPartnerDto(e.getKey(), e.getValue()))
                .orElseGet(wrappedMapper::emptyTopPartner);

        PeakHourBucketEnum peakBucket = hourBuckets.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse(PeakHourBucketEnum.DEFAULT);
        int peakCount = hourBuckets.getOrDefault(peakBucket, 0);
        int peakShare = txs.isEmpty() ? 0 : (int) Math.round((peakCount * 100.0) / txs.size());
        PeakHourPatternDto peakPattern = wrappedMapper.toPeakHourPatternDto(peakBucket, peakShare);

        RewardsWalletDataDto rewards = gamificationService.getRewardsWallet(userId);

        return new WondrWrappedDataDto(
                period,
                WibTimeUtil.formatMonthLabel(period),
                activeDays.size(),
                txs.size(),
                topCategory,
                topMerchant,
                peakPattern,
                topPartner,
                wrappedMapper.toRpgSummaryDto(rewards),
                wrappedMapper.toPersonalityTagline(rewards)
        );
    }

    /** Empty when there is no snapshot or its JSON no longer matches the DTO (then it is recomputed). */
    private Optional<WondrWrappedDataDto> readSnapshot(String userId, String period) {
        return snapshotRepository.findByUserIdAndPeriodYm(userId, period).flatMap(snapshot -> {
            try {
                return Optional.of(objectMapper.readValue(snapshot.getPayloadJson(), WondrWrappedDataDto.class));
            } catch (Exception e) {
                log.warn("Stale wrapped snapshot for user={} period={}, recomputing: {}", userId, period, e.getMessage());
                return Optional.empty();
            }
        });
    }

    /** Best effort: a failed cache write must not fail the request. */
    private void writeSnapshot(String userId, String period, WondrWrappedDataDto data) {
        try {
            snapshotRepository.insertIfAbsent(
                    "wrp_" + CryptoHashUtil.newUuid().substring(0, 8),
                    userId,
                    period,
                    objectMapper.writeValueAsString(data)
            );
        } catch (Exception e) {
            log.warn("Failed to cache wrapped snapshot for user={} period={}: {}", userId, period, e.getMessage());
        }
    }

    private static OffsetDateTime toWib(OffsetDateTime value) {
        return value != null
                ? value.atZoneSameInstant(WibTimeUtil.WIB_ZONE).toOffsetDateTime()
                : WibTimeUtil.nowWib();
    }
}
