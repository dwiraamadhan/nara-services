package id.bni.nara.module.accounts.controller;

import id.bni.nara.common.api.ApiResponse;
import id.bni.nara.common.security.AuthPrincipal;
import id.bni.nara.module.accounts.model.constants.PromoPlacementEnum;
import id.bni.nara.module.accounts.model.dto.request.LinkEwalletRequest;
import id.bni.nara.module.accounts.model.dto.response.AccountItemDto;
import id.bni.nara.module.accounts.model.dto.response.EwalletSummaryItemDto;
import id.bni.nara.module.accounts.model.dto.response.GrowthOverviewDataDto;
import id.bni.nara.module.accounts.model.dto.response.PromoItemDto;
import id.bni.nara.module.accounts.service.AccountsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Accounts, Promos & Growth", description = "Rekening nasabah, ringkasan E-Wallet, promo, & katalog produk Growth")
public class AccountsController {

    private final AccountsService accountsService;

    public AccountsController(AccountsService accountsService) {
        this.accountsService = accountsService;
    }

    @GetMapping("/accounts")
    @Operation(summary = "Daftar rekening milik nasabah terautentikasi")
    public ApiResponse<List<AccountItemDto>> getAccounts(@AuthenticationPrincipal AuthPrincipal principal) {
        return ApiResponse.success(accountsService.getAccounts(principal.userId()));
    }

    @GetMapping("/ewallets/summary")
    @Operation(summary = "Ringkasan e-wallet tertaut milik nasabah")
    public ApiResponse<List<EwalletSummaryItemDto>> getEwalletSummaries(@AuthenticationPrincipal AuthPrincipal principal) {
        return ApiResponse.success(accountsService.getEwalletSummaries(principal.userId()));
    }

    @PostMapping("/ewallets/{providerCode}/link")
    @Operation(summary = "Tautkan e-wallet nasabah; buat baris baru bila belum ada (idempoten)")
    public ApiResponse<EwalletSummaryItemDto> linkEwallet(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable String providerCode,
            @RequestBody(required = false) LinkEwalletRequest request
    ) {
        String phoneNumber = request != null ? request.phoneNumber() : null;
        return ApiResponse.success(accountsService.linkEwallet(principal.userId(), providerCode, phoneNumber));
    }

    @PostMapping("/ewallets/{providerCode}/unlink")
    @Operation(summary = "Putuskan sambungan e-wallet nasabah (idempoten)")
    public ApiResponse<EwalletSummaryItemDto> unlinkEwallet(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable String providerCode
    ) {
        return ApiResponse.success(accountsService.unlinkEwallet(principal.userId(), providerCode));
    }

    @GetMapping("/promos")
    @SecurityRequirements
    @Operation(summary = "Daftar promo pre-login atau dashboard (publik)")
    public ApiResponse<List<PromoItemDto>> getPromos(
            @RequestParam(defaultValue = PromoPlacementEnum.PRELOGIN_CODE) String placement
    ) {
        return ApiResponse.success(accountsService.getPromos(placement));
    }

    @GetMapping("/growth/overview")
    @Operation(summary = "Portofolio dan katalog produk tabungan/investasi Growth")
    public ApiResponse<GrowthOverviewDataDto> getGrowthOverview() {
        return ApiResponse.success(accountsService.getGrowthOverview());
    }
}
