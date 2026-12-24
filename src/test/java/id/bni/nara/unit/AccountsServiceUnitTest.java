package id.bni.nara.unit;

import id.bni.nara.common.constants.CurrencyCodeEnum;
import id.bni.nara.common.constants.ErrorCodeEnum;
import id.bni.nara.common.exception.error.BusinessException;
import id.bni.nara.module.accounts.mapper.AccountMapper;
import id.bni.nara.module.accounts.model.constants.AccountStatusEnum;
import id.bni.nara.module.accounts.model.constants.CardThemeEnum;
import id.bni.nara.module.accounts.model.constants.GrowthProductCatalogEnum;
import id.bni.nara.module.accounts.model.dto.response.AccountItemDto;
import id.bni.nara.module.accounts.model.dto.response.EwalletSummaryItemDto;
import id.bni.nara.module.accounts.model.dto.response.GrowthOverviewDataDto;
import id.bni.nara.module.accounts.model.dto.response.GrowthProductItemDto;
import id.bni.nara.module.accounts.model.dto.response.PromoItemDto;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.model.entity.EwalletAccount;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.accounts.repository.EwalletAccountRepository;
import id.bni.nara.module.accounts.repository.EwalletProviderRepository;
import id.bni.nara.module.accounts.model.entity.EwalletProvider;
import java.util.Optional;
import id.bni.nara.module.accounts.service.AccountsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountsServiceUnitTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private EwalletAccountRepository ewalletAccountRepository;

    @Mock
    private EwalletProviderRepository ewalletProviderRepository;

    private AccountMapper accountMapper;
    private AccountsService accountsService;

    @BeforeEach
    void setUp() {
        accountMapper = new AccountMapper();
        accountsService = new AccountsService(accountRepository, ewalletAccountRepository, ewalletProviderRepository, accountMapper);
    }

    @Test
    void getAccounts_queriesActiveStatusAndMapsViaAccountMapper() {
        Account account = new Account();
        account.setId("acc-001");
        account.setUserId("usr-001");
        account.setProductName("BNI Taplus Muda");
        account.setAccountNumber("1234567890");
        account.setIsPrimary(1);
        account.setCurrency("IDR ");
        account.setStatus(AccountStatusEnum.ACTIVE.name());
        account.setEffectiveBalance(new BigDecimal("1500000.00"));
        account.setCardTheme(CardThemeEnum.ORANGE.getTheme());

        when(accountRepository.findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                "usr-001", AccountStatusEnum.ACTIVE.name()))
                .thenReturn(List.of(account));

        List<AccountItemDto> result = accountsService.getAccounts("usr-001");

        verify(accountRepository).findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                "usr-001", AccountStatusEnum.ACTIVE.name());
        assertThat(result).hasSize(1);
        AccountItemDto dto = result.getFirst();
        assertThat(dto.id()).isEqualTo("acc-001");
        assertThat(dto.productName()).isEqualTo("BNI Taplus Muda");
        assertThat(dto.accountNumber()).isEqualTo("1234567890");
        assertThat(dto.maskedAccountNumber()).isEqualTo("******890");
        assertThat(dto.isPrimary()).isTrue();
        assertThat(dto.currency()).isEqualTo(CurrencyCodeEnum.IDR.name());
        assertThat(dto.effectiveBalance()).isEqualByComparingTo("1500000.00");
        assertThat(dto.cardTheme()).isEqualTo(CardThemeEnum.ORANGE.getTheme());
    }

    @Test
    void getEwalletSummaries_mapsLinkedBalanceAndUnlinkedNullBalance() {
        EwalletAccount linked = new EwalletAccount();
        linked.setProviderCode("GOPAY");
        linked.setProviderName("GoPay");
        linked.setIsLinked(1);
        linked.setCachedBalance(new BigDecimal("250000.00"));

        EwalletAccount unlinked = new EwalletAccount();
        unlinked.setProviderCode("OVO");
        unlinked.setProviderName("OVO");
        unlinked.setIsLinked(0);
        unlinked.setCachedBalance(new BigDecimal("50000.00"));

        when(ewalletAccountRepository.findByUserIdOrderByProviderCodeAsc("usr-001"))
                .thenReturn(List.of(linked, unlinked));

        List<EwalletSummaryItemDto> result = accountsService.getEwalletSummaries("usr-001");

        assertThat(result).hasSize(2);
        assertThat(result.get(0)).isEqualTo(new EwalletSummaryItemDto(null, "GOPAY", "GoPay", true, new BigDecimal("250000.00"), null));
        assertThat(result.get(1)).isEqualTo(new EwalletSummaryItemDto(null, "OVO", "OVO", false, null, null));
    }

    @Test
    void getEwalletSummaries_appendsActiveProvidersWithoutAccountAsUnlinked() {
        EwalletAccount gopay = new EwalletAccount();
        gopay.setProviderCode("GOPAY");
        gopay.setProviderName("GoPay");
        gopay.setIsLinked(1);
        gopay.setCachedBalance(new BigDecimal("100000.00"));
        when(ewalletAccountRepository.findByUserIdOrderByProviderCodeAsc("usr-001")).thenReturn(List.of(gopay));

        EwalletProvider ownedProvider = provider("gopay", "GoPay", 1);
        EwalletProvider dana = provider("DANA", "DANA", 1);
        EwalletProvider inactive = provider("SHOPEEPAY", "ShopeePay", 0);
        when(ewalletProviderRepository.findAllByOrderByProviderNameAsc())
                .thenReturn(List.of(dana, ownedProvider, inactive));

        List<EwalletSummaryItemDto> result = accountsService.getEwalletSummaries("usr-001");

        assertThat(result).containsExactly(
                new EwalletSummaryItemDto(null, "GOPAY", "GoPay", true, new BigDecimal("100000.00"), null),
                new EwalletSummaryItemDto(null, "DANA", "DANA", false, null, null));
    }

    private static EwalletProvider provider(String code, String name, int active) {
        EwalletProvider provider = new EwalletProvider();
        provider.setProviderCode(code);
        provider.setProviderName(name);
        provider.setIsActive(active);
        return provider;
    }

    private void givenActiveProvider(String code, String name) {
        EwalletProvider provider = new EwalletProvider();
        provider.setProviderCode(code);
        provider.setProviderName(name);
        provider.setIsActive(1);
        when(ewalletProviderRepository.findById(code)).thenReturn(Optional.of(provider));
    }

    private static EwalletAccount wallet(String code, String phone, int linked) {
        EwalletAccount wallet = new EwalletAccount();
        wallet.setProviderCode(code);
        wallet.setProviderName(code);
        wallet.setPhoneNumber(phone);
        wallet.setIsLinked(linked);
        wallet.setCachedBalance(BigDecimal.ZERO);
        return wallet;
    }

    @Test
    void linkEwallet_setsLinkedOnCallersRowAndMasksPhone() {
        givenActiveProvider("LINKAJA", "LinkAja!");
        EwalletAccount linkAja = wallet("LINKAJA", "081200001111", 0);
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr-001", "LINKAJA"))
                .thenReturn(List.of(linkAja));

        EwalletSummaryItemDto result = accountsService.linkEwallet("usr-001", " linkaja ", null);

        assertThat(linkAja.isLinkedAccount()).isTrue();
        verify(ewalletAccountRepository).save(linkAja);
        assertThat(result).isEqualTo(new EwalletSummaryItemDto(null, "LINKAJA", "LINKAJA", true, BigDecimal.ZERO, "0812****1111"));
    }

    @Test
    void linkEwallet_isIdempotentWhenAlreadyLinked() {
        givenActiveProvider("GOPAY", "GoPay");
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr-001", "GOPAY"))
                .thenReturn(List.of(wallet("GOPAY", "081200001111", 1)));

        accountsService.linkEwallet("usr-001", "GOPAY", null);

        verify(ewalletAccountRepository, never()).save(any());
    }

    @Test
    void linkEwallet_createsLinkedRowWithNumberFromOtherWallet() {
        givenActiveProvider("OVO", "OVO");
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr-001", "OVO")).thenReturn(List.of());
        when(ewalletAccountRepository.findByUserIdOrderByProviderCodeAsc("usr-001"))
                .thenReturn(List.of(wallet("GOPAY", "081200001111", 1)));

        EwalletSummaryItemDto result = accountsService.linkEwallet("usr-001", "OVO", null);

        ArgumentCaptor<EwalletAccount> saved = ArgumentCaptor.forClass(EwalletAccount.class);
        verify(ewalletAccountRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo("usr-001");
        assertThat(saved.getValue().getPhoneNumber()).isEqualTo("081200001111");
        assertThat(saved.getValue().getId()).startsWith("ew_").hasSizeLessThanOrEqualTo(36);
        assertThat(result).isEqualTo(new EwalletSummaryItemDto(
                saved.getValue().getId(), "OVO", "OVO", true, BigDecimal.ZERO, "0812****1111"));
    }

    @Test
    void linkEwallet_usesPhoneNumberFromRequestWhenGiven() {
        givenActiveProvider("OVO", "OVO");
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr-001", "OVO")).thenReturn(List.of());

        accountsService.linkEwallet("usr-001", "OVO", "085799998888");

        ArgumentCaptor<EwalletAccount> saved = ArgumentCaptor.forClass(EwalletAccount.class);
        verify(ewalletAccountRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getPhoneNumber()).isEqualTo("085799998888");
    }

    @Test
    void linkEwallet_rejectsWhenNoPhoneNumberAnywhere() {
        givenActiveProvider("OVO", "OVO");
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr-001", "OVO")).thenReturn(List.of());
        when(ewalletAccountRepository.findByUserIdOrderByProviderCodeAsc("usr-001")).thenReturn(List.of());

        assertThatThrownBy(() -> accountsService.linkEwallet("usr-001", "OVO", null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCodeEnum.VALIDATION_ERROR);
        verify(ewalletAccountRepository, never()).saveAndFlush(any());
    }

    @Test
    void linkEwallet_concurrentInsertBecomesConflictInsteadOf500() {
        givenActiveProvider("OVO", "OVO");
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr-001", "OVO")).thenReturn(List.of());
        when(ewalletAccountRepository.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("uq_ewallet_accounts"));

        assertThatThrownBy(() -> accountsService.linkEwallet("usr-001", "OVO", "085799998888"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCodeEnum.DUPLICATE_CODE);
    }

    @Test
    void linkEwallet_rejectsMalformedPhoneNumber() {
        givenActiveProvider("OVO", "OVO");
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr-001", "OVO")).thenReturn(List.of());

        assertThatThrownBy(() -> accountsService.linkEwallet("usr-001", "OVO", "12345"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCodeEnum.VALIDATION_ERROR);
    }

    @Test
    void unlinkEwallet_clearsLinkAndHidesBalance() {
        EwalletAccount gopay = wallet("GOPAY", "081200001111", 1);
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr-001", "GOPAY")).thenReturn(List.of(gopay));

        EwalletSummaryItemDto result = accountsService.unlinkEwallet("usr-001", "GOPAY");

        assertThat(gopay.isLinkedAccount()).isFalse();
        verify(ewalletAccountRepository).save(gopay);
        assertThat(result.isLinked()).isFalse();
        assertThat(result.balance()).isNull();
    }

    @Test
    void unlinkEwallet_isIdempotentWhenAlreadyUnlinked() {
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr-001", "LINKAJA"))
                .thenReturn(List.of(wallet("LINKAJA", "081200001111", 0)));

        accountsService.unlinkEwallet("usr-001", "LINKAJA");

        verify(ewalletAccountRepository, never()).save(any());
    }

    @Test
    void unlinkEwallet_throwsNotFoundWhenNoRow() {
        when(ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase("usr-001", "OVO")).thenReturn(List.of());

        assertThatThrownBy(() -> accountsService.unlinkEwallet("usr-001", "OVO"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCodeEnum.RECIPIENT_NOT_FOUND);
    }

    @Test
    void linkEwallet_throwsNotFoundForUnknownOrInactiveProvider() {
        when(ewalletProviderRepository.findById("SHOPEEPAY")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountsService.linkEwallet("usr-001", "SHOPEEPAY", null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCodeEnum.RECIPIENT_NOT_FOUND);
    }

    @Test
    void getPromos_resolvesPreloginAndDashboardPlacementsWithFormattedPeriods() {
        List<PromoItemDto> preloginLower = accountsService.getPromos("prelogin");
        List<PromoItemDto> preloginUpper = accountsService.getPromos("PRELOGIN");
        List<PromoItemDto> dashboardExplicit = accountsService.getPromos("dashboard");
        List<PromoItemDto> dashboardFallback = accountsService.getPromos(null);

        assertThat(preloginLower).extracting(PromoItemDto::id)
                .containsExactly("prm_pre_01", "prm_pre_02");
        assertThat(preloginUpper).isEqualTo(preloginLower);
        assertThat(preloginLower).allSatisfy(item -> assertThat(item.periodLabel()).isNotBlank());

        assertThat(dashboardExplicit).extracting(PromoItemDto::id)
                .containsExactly("prm_dash_01", "prm_dash_02");
        assertThat(dashboardFallback).isEqualTo(dashboardExplicit);
        assertThat(dashboardExplicit).allSatisfy(item -> assertThat(item.periodLabel()).isNotBlank());
    }

    @Test
    void getGrowthOverview_returnsPortfolioAndFiveCatalogProducts() {
        GrowthOverviewDataDto overview = accountsService.getGrowthOverview();

        assertThat(overview.portfolio().categoryName()).isEqualTo("Dana Pensiun");
        assertThat(overview.portfolio().totalValue()).isEqualByComparingTo("2500000");
        assertThat(overview.portfolio().growthAmount()).isEqualByComparingTo("12500");
        assertThat(overview.portfolio().growthPercentage()).isEqualByComparingTo("0.5");

        assertThat(overview.products()).hasSize(5);
        assertThat(overview.products()).extracting(GrowthProductItemDto::code)
                .containsExactly(
                        GrowthProductCatalogEnum.LIFE_GOALS.name(),
                        GrowthProductCatalogEnum.DEPOSITO.name(),
                        GrowthProductCatalogEnum.REKSA_DANA.name(),
                        GrowthProductCatalogEnum.OBLIGASI_SUKUK.name(),
                        GrowthProductCatalogEnum.EMAS.name()
                );
        assertThat(overview.products()).extracting(GrowthProductItemDto::isAvailable)
                .containsExactly(false, false, true, true, true);
    }
}
