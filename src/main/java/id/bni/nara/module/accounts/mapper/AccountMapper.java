package id.bni.nara.module.accounts.mapper;

import id.bni.nara.common.util.AccountMaskingUtil;
import id.bni.nara.module.accounts.model.constants.GrowthPortfolioCatalogEnum;
import id.bni.nara.module.accounts.model.constants.GrowthProductCatalogEnum;
import id.bni.nara.module.accounts.model.constants.PromoCatalogEnum;
import id.bni.nara.module.accounts.model.dto.response.AccountItemDto;
import id.bni.nara.module.accounts.model.dto.response.EwalletSummaryItemDto;
import id.bni.nara.module.accounts.model.dto.response.GrowthPortfolioDto;
import id.bni.nara.module.accounts.model.dto.response.GrowthProductItemDto;
import id.bni.nara.module.accounts.model.dto.response.PromoItemDto;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.model.entity.EwalletAccount;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class AccountMapper {

    public AccountItemDto toAccountItemDto(Account entity) {
        if (entity == null) {
            return null;
        }
        return new AccountItemDto(
                entity.getId(),
                entity.getProductName(),
                entity.getAccountNumber(),
                AccountMaskingUtil.maskAccountNumber(entity.getAccountNumber()),
                entity.isPrimaryAccount(),
                entity.getCurrency() != null ? entity.getCurrency().trim() : null,
                entity.getEffectiveBalance() != null ? entity.getEffectiveBalance() : BigDecimal.ZERO,
                entity.getCardTheme()
        );
    }

    public EwalletSummaryItemDto toEwalletSummaryDto(EwalletAccount entity) {
        if (entity == null) {
            return null;
        }
        return new EwalletSummaryItemDto(
                entity.getId(),
                entity.getProviderCode(),
                entity.getProviderName(),
                entity.isLinkedAccount(),
                entity.isLinkedAccount() ? entity.getCachedBalance() : null,
                AccountMaskingUtil.maskPhoneNumber(entity.getPhoneNumber())
        );
    }

    public PromoItemDto toPromoItemDto(PromoCatalogEnum promo, String periodLabel) {
        if (promo == null) {
            return null;
        }
        return new PromoItemDto(
                promo.getId(),
                periodLabel,
                promo.getTitle(),
                promo.getSubtitle(),
                promo.getTag(),
                promo.getImageUrl(),
                promo.getBgColor()
        );
    }

    public GrowthPortfolioDto toGrowthPortfolioDto(GrowthPortfolioCatalogEnum portfolio) {
        if (portfolio == null) {
            return null;
        }
        return new GrowthPortfolioDto(
                portfolio.getCategoryName(),
                portfolio.getTotalValue(),
                portfolio.getGrowthAmount(),
                portfolio.getGrowthPercentage()
        );
    }

    public GrowthProductItemDto toGrowthProductItemDto(GrowthProductCatalogEnum product) {
        if (product == null) {
            return null;
        }
        return new GrowthProductItemDto(
                product.name(),
                product.getEyebrow(),
                product.getName(),
                product.getPartnerName(),
                product.getBadge(),
                product.getDescription(),
                product.isAvailable(),
                product.getUnavailableTitle(),
                product.getUnavailableMessage()
        );
    }
}
