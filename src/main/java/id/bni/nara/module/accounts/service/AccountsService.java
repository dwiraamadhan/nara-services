package id.bni.nara.module.accounts.service;

import id.bni.nara.common.constants.ErrorCodeEnum;
import id.bni.nara.common.exception.error.BusinessException;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.accounts.mapper.AccountMapper;
import id.bni.nara.module.accounts.model.constants.AccountStatusEnum;
import id.bni.nara.module.accounts.model.constants.GrowthPortfolioCatalogEnum;
import id.bni.nara.module.accounts.model.constants.GrowthProductCatalogEnum;
import id.bni.nara.module.accounts.model.constants.PromoCatalogEnum;
import id.bni.nara.module.accounts.model.constants.PromoPeriodTypeEnum;
import id.bni.nara.module.accounts.model.constants.PromoPlacementEnum;
import id.bni.nara.module.accounts.model.dto.response.AccountItemDto;
import id.bni.nara.module.accounts.model.dto.response.EwalletSummaryItemDto;
import id.bni.nara.module.accounts.model.dto.response.GrowthOverviewDataDto;
import id.bni.nara.module.accounts.model.dto.response.GrowthPortfolioDto;
import id.bni.nara.module.accounts.model.dto.response.GrowthProductItemDto;
import id.bni.nara.module.accounts.model.dto.response.PromoItemDto;
import id.bni.nara.module.accounts.model.entity.EwalletAccount;
import id.bni.nara.module.accounts.model.entity.EwalletProvider;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.accounts.repository.EwalletAccountRepository;
import id.bni.nara.module.accounts.repository.EwalletProviderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.regex.Pattern;
import java.util.UUID;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountsService {

    private static final DateTimeFormatter PROMO_DAY_MONTH =
            DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID"));

    private final AccountRepository accountRepository;
    private static final Pattern PHONE_NUMBER_PATTERN = Pattern.compile("^08\\d{8,11}$");

    private final EwalletAccountRepository ewalletAccountRepository;
    private final EwalletProviderRepository ewalletProviderRepository;
    private final AccountMapper accountMapper;

    @Transactional(readOnly = true)
    public List<AccountItemDto> getAccounts(String userId) {
        return accountRepository
                .findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(userId, AccountStatusEnum.ACTIVE.name())
                .stream()
                .map(accountMapper::toAccountItemDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<EwalletSummaryItemDto> getEwalletSummaries(String userId) {
        List<EwalletAccount> wallets = ewalletAccountRepository.findByUserIdOrderByProviderCodeAsc(userId);
        Set<String> owned = new HashSet<>();
        wallets.forEach(wallet -> owned.add(wallet.getProviderCode().toUpperCase(Locale.ROOT)));
        // Active providers added from the Web Admin show up unlinked; id stays null until a link creates the row.
        Stream<EwalletSummaryItemDto> notYetOwned = ewalletProviderRepository.findAllByOrderByProviderNameAsc().stream()
                .filter(EwalletProvider::isActiveProvider)
                .filter(provider -> !owned.contains(provider.getProviderCode().toUpperCase(Locale.ROOT)))
                .map(provider -> new EwalletSummaryItemDto(
                        null, provider.getProviderCode(), provider.getProviderName(), false, null, null));
        return Stream.concat(wallets.stream().map(accountMapper::toEwalletSummaryDto), notYetOwned).toList();
    }

    /**
     * Links the caller's e-wallet for this provider. An existing row is just flagged as linked
     * (idempotent). Without a row, a new linked one is created with the phone number from the
     * request, or else the number on the caller's other e-wallets (USERS has no phone column).
     */
    @Transactional
    public EwalletSummaryItemDto linkEwallet(String userId, String providerCode, String phoneNumber) {
        EwalletProvider provider = (providerCode == null || providerCode.isBlank())
                ? null
                : ewalletProviderRepository.findById(providerCode.trim().toUpperCase(Locale.ROOT))
                        .filter(EwalletProvider::isActiveProvider)
                        .orElse(null);
        if (provider == null) {
            throw new BusinessException(ErrorCodeEnum.RECIPIENT_NOT_FOUND, "Penyedia e-wallet tidak ditemukan atau sedang nonaktif.");
        }
        OffsetDateTime now = OffsetDateTime.now(WibTimeUtil.WIB_ZONE);
        List<EwalletAccount> wallets =
                ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase(userId, provider.getProviderCode());
        if (!wallets.isEmpty()) {
            EwalletAccount wallet = wallets.stream()
                    .filter(candidate -> !candidate.isLinkedAccount())
                    .findFirst()
                    .orElse(wallets.getFirst());
            if (!wallet.isLinkedAccount()) {
                wallet.setIsLinked(1);
                wallet.setUpdatedAt(now);
                ewalletAccountRepository.save(wallet);
                log.info("E-wallet linked provider={}", wallet.getProviderCode());
            }
            return accountMapper.toEwalletSummaryDto(wallet);
        }

        String phone = resolveLinkPhoneNumber(userId, phoneNumber);
        EwalletAccount wallet = new EwalletAccount();
        // EWALLET_ACCOUNTS.id is VARCHAR2(36): "ew_" + 32 hex chars fits, a dashed UUID would not.
        wallet.setId("ew_" + UUID.randomUUID().toString().replace("-", ""));
        wallet.setUserId(userId);
        wallet.setProviderCode(provider.getProviderCode());
        wallet.setProviderName(provider.getProviderName());
        wallet.setPhoneNumber(phone);
        wallet.setIsLinked(1);
        wallet.setCachedBalance(BigDecimal.ZERO);
        wallet.setCreatedAt(now);
        wallet.setUpdatedAt(now);
        try {
            // Flush now so a concurrent link (double tap) hits the unique key here, not at commit.
            ewalletAccountRepository.saveAndFlush(wallet);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(ErrorCodeEnum.DUPLICATE_CODE, "E-wallet ini baru saja disambungkan. Muat ulang halaman, ya.");
        }
        log.info("E-wallet created and linked provider={}", provider.getProviderCode());
        return accountMapper.toEwalletSummaryDto(wallet);
    }

    /** Marks the caller's wallets for this provider as not linked; cached balance is kept. Idempotent. */
    @Transactional
    public EwalletSummaryItemDto unlinkEwallet(String userId, String providerCode) {
        List<EwalletAccount> wallets = providerCode == null || providerCode.isBlank()
                ? List.of()
                : ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase(userId, providerCode.trim());
        if (wallets.isEmpty()) {
            throw new BusinessException(ErrorCodeEnum.RECIPIENT_NOT_FOUND, "E-wallet ini belum terdaftar di akunmu.");
        }
        OffsetDateTime now = OffsetDateTime.now(WibTimeUtil.WIB_ZONE);
        wallets.stream().filter(EwalletAccount::isLinkedAccount).forEach(wallet -> {
            wallet.setIsLinked(0);
            wallet.setUpdatedAt(now);
            ewalletAccountRepository.save(wallet);
            log.info("E-wallet unlinked provider={}", wallet.getProviderCode());
        });
        return accountMapper.toEwalletSummaryDto(wallets.getFirst());
    }

    private String resolveLinkPhoneNumber(String userId, String phoneNumber) {
        if (phoneNumber != null && !phoneNumber.isBlank()) {
            String trimmed = phoneNumber.trim();
            if (!PHONE_NUMBER_PATTERN.matcher(trimmed).matches()) {
                throw new BusinessException(ErrorCodeEnum.VALIDATION_ERROR, "Nomor HP harus diawali 08 dan terdiri dari 10–13 digit.");
            }
            return trimmed;
        }
        // Same order as getEwalletSummaries, so the number the app shows is the number saved.
        return ewalletAccountRepository.findByUserIdOrderByProviderCodeAsc(userId).stream()
                .map(EwalletAccount::getPhoneNumber)
                .filter(candidate -> candidate != null && !candidate.isBlank())
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCodeEnum.VALIDATION_ERROR, "Masukkan nomor HP untuk menyambungkan e-wallet ini."));
    }

    public List<PromoItemDto> getPromos(String placement) {
        PromoPlacementEnum resolvedPlacement = PromoPlacementEnum.from(placement);
        YearMonth currentYm = YearMonth.now(WibTimeUtil.WIB_ZONE);

        return PromoCatalogEnum.findByPlacement(resolvedPlacement).stream()
                .map(promo -> accountMapper.toPromoItemDto(
                        promo,
                        formatPromoPeriod(promo.getPeriodType(), currentYm)
                ))
                .toList();
    }

    public GrowthOverviewDataDto getGrowthOverview() {
        GrowthPortfolioDto portfolio = accountMapper.toGrowthPortfolioDto(GrowthPortfolioCatalogEnum.DANA_PENSIUN);
        List<GrowthProductItemDto> products = Arrays.stream(GrowthProductCatalogEnum.values())
                .map(accountMapper::toGrowthProductItemDto)
                .toList();
        return new GrowthOverviewDataDto(portfolio, products);
    }

    private String formatPromoPeriod(PromoPeriodTypeEnum periodType, YearMonth currentYm) {
        return switch (periodType) {
            case CURRENT_MONTH -> "1 - " + currentYm.atEndOfMonth().format(PROMO_DAY_MONTH);
            case CROSS_MONTH_TEN -> currentYm.atDay(1).format(PROMO_DAY_MONTH)
                    + " - " + currentYm.plusMonths(1).atDay(10).format(PROMO_DAY_MONTH);
            case TWO_MONTH_WINDOW -> currentYm.minusMonths(1).atDay(1).format(PROMO_DAY_MONTH)
                    + " - " + currentYm.atEndOfMonth().format(PROMO_DAY_MONTH);
        };
    }
}
