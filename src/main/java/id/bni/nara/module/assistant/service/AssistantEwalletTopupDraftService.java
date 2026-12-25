package id.bni.nara.module.assistant.service;

import id.bni.nara.common.util.CryptoHashUtil;
import id.bni.nara.common.util.IdrFormatter;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.accounts.model.constants.AccountStatusEnum;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.model.entity.EwalletAccount;
import id.bni.nara.module.accounts.model.entity.EwalletProvider;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.accounts.repository.EwalletAccountRepository;
import id.bni.nara.module.accounts.repository.EwalletProviderRepository;
import id.bni.nara.module.assistant.mapper.AssistantMapper;
import id.bni.nara.module.assistant.model.constants.AssistantErrorEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIdPrefixEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentOutcomeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantPolicyEnum;
import id.bni.nara.module.assistant.model.constants.AssistantReplyMessageEnum;
import id.bni.nara.module.assistant.model.constants.EwalletTopupStatusEnum;
import id.bni.nara.module.assistant.model.dto.request.AssistantChatRequest;
import id.bni.nara.module.assistant.model.dto.request.AssistantTopupBillInquiryRequest;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.model.dto.response.AssistantNotFoundPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantTopupBillOptionDto;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.repository.EwalletTopupDraftRepository;
import id.bni.nara.module.assistant.repository.EwalletTopupRepository;
import id.bni.nara.module.assistant.support.AssistantSourceAccountSelector;
import id.bni.nara.module.assistant.validator.EwalletTopupPolicyValidator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Handles conversational e-wallet top-up intents: wallet lookup, ambiguity/clarification prompts,
 * pre-flight balance validation, and single-use draft creation.
 */
@Service
public class AssistantEwalletTopupDraftService {

    public static final String FORM_TOPUP_SESSION_ID = "form-topup";
    private static final String FORM_TOPUP_MESSAGE = "top-up form";
    private static final Pattern PHONE_NUMBER = Pattern.compile("(?<!\\d)(?:\\+?62|0)[ -]?(8\\d{1,3}(?:[ -]?\\d{3,4}){2})(?!\\d)");
    private static final String FAMILY = "(?:anak|adik|adek|kakak|mama|mamah|ibu|bapak|ayah|papa|papah|bunda|umi|abi|istri|suami"
            + "|pacar|ortu|nenek|kakek|teman|temen|tante|bokap|nyokap|sepupu|ponakan|keponakan|saudara)(?:ku|nya)?";
    private static final String WALLET = "(?:go\\s?pay|ovo|link\\s?aja|e-?wallet)(?:nya)?";
    /**
     * Someone else's wallet: "gopay mama", "gopay 50rb buat adik", "isiin adikku gopay", "gopay ke siti".
     * "buat beli kado mama" is only the purpose. shortcut: "gopay siti" without "ke" is not caught, the draft
     * still shows the user's own number; check the contact list here if that turns out to be common.
     */
    private static final Pattern OTHER_OWNER = Pattern.compile(
            "\\b" + WALLET + "\\s+(?:(?:rp\\s*)?[\\d.,]+\\s*(?:rb|rbu|ribu|rebu|k|jt|juta)?\\s+|(?:punya|milik|buat|untuk|utk|ke|no|nomor|nomer|akun|si)\\s+)*" + FAMILY + "\\b"
                    + "|\\b(?:isi\\w*|top\\s?-?up\\w*)\\s+(?:buat\\s+|untuk\\s+)?" + FAMILY + "\\b"
                    + "|\\bke\\s+" + FAMILY + "\\b"
                    // "50rb buat ongkos ke kampus" / "mau ke bandung" name a place, not an owner.
                    + "|^(?!.*\\b(?:buat|untuk|utk|bwt|biar|ongkos)\\b.*\\bke\\b)(?!.*\\bmau\\s+ke\\b).*\\bke\\s+(?!(?:no|nomor|nomer|nmr|wallet|hp|nomorku|aku|saya|gue|gua|gw|akun|akunku|rekening|rek|saldo|dompet|yang|yg|sini"
                    + "|utama|biasa|go|gopay\\w*|ovo\\w*|link\\w*|e|ewallet)\\b)\\p{L}{3,}");

    private final EwalletAccountRepository ewalletAccountRepository;
    private final EwalletProviderRepository ewalletProviderRepository;
    private final EwalletTopupDraftRepository ewalletTopupDraftRepository;
    private final AccountRepository accountRepository;
    private final AssistantMapper assistantMapper;
    private final EwalletTopupPolicyValidator ewalletTopupPolicyValidator;
    private final EwalletTopupRepository ewalletTopupRepository;

    @Autowired
    public AssistantEwalletTopupDraftService(
            EwalletAccountRepository ewalletAccountRepository,
            EwalletProviderRepository ewalletProviderRepository,
            EwalletTopupDraftRepository ewalletTopupDraftRepository,
            AccountRepository accountRepository,
            AssistantMapper assistantMapper,
            EwalletTopupPolicyValidator ewalletTopupPolicyValidator,
            EwalletTopupRepository ewalletTopupRepository
    ) {
        this.ewalletAccountRepository = ewalletAccountRepository;
        this.ewalletProviderRepository = ewalletProviderRepository;
        this.ewalletTopupDraftRepository = ewalletTopupDraftRepository;
        this.accountRepository = accountRepository;
        this.assistantMapper = assistantMapper;
        this.ewalletTopupPolicyValidator = ewalletTopupPolicyValidator;
        this.ewalletTopupRepository = ewalletTopupRepository;
    }

    public AssistantEwalletTopupDraftService(
            EwalletAccountRepository ewalletAccountRepository,
            EwalletProviderRepository ewalletProviderRepository,
            EwalletTopupDraftRepository ewalletTopupDraftRepository,
            AccountRepository accountRepository,
            AssistantMapper assistantMapper,
            EwalletTopupPolicyValidator ewalletTopupPolicyValidator
    ) {
        this(ewalletAccountRepository, ewalletProviderRepository, ewalletTopupDraftRepository,
                accountRepository, assistantMapper, ewalletTopupPolicyValidator, null);
    }

    @Transactional
    public AssistantChatResponse handleTopupEwalletIntent(
            String userId,
            String intentId,
            AssistantChatRequest chatRequest,
            String providerCode,
            String walletLabelHint,
            Long amount,
            BiConsumer<String, AssistantPayload> persistIntentNow
    ) {
        if (providerCode == null) {
            providerCode = resolveProviderFromAliases(chatRequest.message()).orElse(null);
        }
        Optional<AssistantChatResponse> unsupported = unsupportedProviderResponse(intentId, providerCode);
        if (unsupported.isPresent()) {
            return unsupported.get();
        }
        List<EwalletAccount> matchingWallets = resolveTargetWallets(
                userId, providerCode, chatRequest.selectedOptionId(), walletLabelHint
        );
        boolean choseWallet = chatRequest.selectedOptionId() != null && !chatRequest.selectedOptionId().isBlank();
        if (!choseWallet && !matchingWallets.isEmpty() && targetsOtherWallet(chatRequest.message(), matchingWallets)) {
            return AssistantChatResponse.textOnly(intentId, AssistantIntentTypeEnum.GENERAL_HELP,
                    AssistantReplyMessageEnum.TOPUP_OTHER_OWNER.format(matchingWallets.stream()
                            .map(wallet -> wallet.getProviderName() + " " + wallet.getPhoneNumber())
                            .collect(Collectors.joining(", "))));
        }
        if (matchingWallets.isEmpty()) {
            return buildWalletNotFoundResponse(intentId, providerCode);
        }
        if (matchingWallets.size() > 1) {
            return buildMultipleWalletsResponse(intentId, amount, matchingWallets);
        }

        EwalletAccount targetWallet = matchingWallets.getFirst();
        boolean repeatedFromHistory = false;
        if (amount == null || amount <= 0) {
            if (Tier0IndonesianParser.isRepeatIntent(chatRequest.message())) {
                Optional<Long> repeated = findLastSuccessfulTopupAmount(userId, targetWallet.getId());
                if (repeated.isPresent()) {
                    amount = repeated.get();
                    repeatedFromHistory = true;
                }
            }
            if (amount == null || amount <= 0) {
                // Remembered for 5 minutes, so a reply of just "200rb" completes this top-up.
                persistIntentNow.accept(AssistantIntentOutcomeEnum.TOPUP_AWAITING_AMOUNT.name(), null);
                return buildAmountClarificationResponse(intentId, targetWallet);
            }
        }

        BigDecimal requestedAmount = BigDecimal.valueOf(amount);
        EwalletProvider provider = ewalletProviderRepository.findById(targetWallet.getProviderCode()).orElse(null);
        ewalletTopupPolicyValidator.validateProviderPolicy(targetWallet.getProviderCode(), provider, requestedAmount);

        List<Account> activeSourceAccounts = loadActiveSourceAccounts(userId);
        Account sourceAccount = AssistantSourceAccountSelector.selectPreferredOrPrimary(
                activeSourceAccounts, chatRequest.preferredSourceAccountId()
        );
        BigDecimal adminFee = ewalletTopupPolicyValidator.resolveEffectiveFee(provider);
        BigDecimal requiredAmount = requestedAmount.add(adminFee);

        if (sourceAccount.getEffectiveBalance().compareTo(requiredAmount) < 0) {
            return buildInsufficientBalanceResponse(intentId, sourceAccount, activeSourceAccounts, requiredAmount);
        }

        persistIntentNow.accept(AssistantIntentTypeEnum.TOPUP_BILL_INTENT.name(), null);

        String inquiryToken = createAndPersistTopupDraft(
                userId, intentId, targetWallet, sourceAccount, requestedAmount, adminFee
        );
        AssistantChatResponse response = buildTopupDraftReadyResponse(
                intentId, targetWallet, sourceAccount, amount, adminFee, inquiryToken
        );
        if (repeatedFromHistory) {
            String providerName = targetWallet.getProviderName() != null
                    ? targetWallet.getProviderName()
                    : targetWallet.getProviderCode();
            return response.withReplyText(AssistantReplyMessageEnum.TOPUP_REPEAT_DRAFT_READY.format(
                    providerName, targetWallet.getPhoneNumber(), IdrFormatter.formatIdr(amount)));
        }
        return response;
    }

    /**
     * Draft for the top-up form: same rules as the chat path (linked wallet, provider limits, fee,
     * balance check, single-use 5-minute token), but the wallet is chosen explicitly on screen.
     */
    @Transactional
    public AssistantChatResponse handleFormTopupInquiry(
            String userId,
            String intentId,
            AssistantTopupBillInquiryRequest inquiryRequest,
            BiConsumer<String, AssistantPayload> persistIntentNow
    ) {
        EwalletAccount wallet = ewalletAccountRepository
                .findByIdAndUserId(inquiryRequest.ewalletAccountId().trim(), userId)
                .orElseThrow(AssistantErrorEnum.EWALLET_ACCOUNT_NOT_FOUND::toException);
        String sourceAccountId = inquiryRequest.sourceAccountId().trim();
        // The form names its source explicitly: never swap it for the primary account like chat does.
        if (loadActiveSourceAccounts(userId).stream().noneMatch(account -> account.getId().equals(sourceAccountId))) {
            throw AssistantErrorEnum.SOURCE_ACCOUNT_INVALID.toException();
        }
        AssistantChatRequest formRequest = new AssistantChatRequest(
                FORM_TOPUP_SESSION_ID,
                FORM_TOPUP_MESSAGE,
                sourceAccountId,
                wallet.getId(),
                null
        );
        return handleTopupEwalletIntent(
                userId, intentId, formRequest, wallet.getProviderCode(), null, inquiryRequest.amount(), persistIntentNow
        );
    }

    private Optional<Long> findLastSuccessfulTopupAmount(String userId, String ewalletAccountId) {
        if (ewalletTopupRepository == null || ewalletAccountId == null) {
            return Optional.empty();
        }
        List<BigDecimal> amounts = ewalletTopupRepository.findRecentSuccessfulTopupAmountsByWallet(
                userId, ewalletAccountId, EwalletTopupStatusEnum.SUCCESS.name(), PageRequest.of(0, 1)
        );
        if (amounts == null || amounts.isEmpty() || amounts.getFirst() == null) {
            return Optional.empty();
        }
        long val = amounts.getFirst().longValue();
        return val > 0 ? Optional.of(val) : Optional.empty();
    }

    /** A provider admins keep inactive (EWALLET_PROVIDERS.is_active = 0): say so and list the ones NARA can top up. */
    private Optional<AssistantChatResponse> unsupportedProviderResponse(String intentId, String providerCode) {
        if (providerCode == null) {
            return Optional.empty();
        }
        return ewalletProviderRepository.findById(providerCode.toUpperCase(Locale.ROOT))
                .filter(provider -> !provider.isActiveProvider())
                .map(provider -> new AssistantChatResponse(
                        intentId,
                        AssistantIntentTypeEnum.GENERAL_HELP.name(),
                        AssistantReplyMessageEnum.EWALLET_PROVIDER_UNSUPPORTED.format(
                                provider.getProviderName(),
                                ewalletProviderRepository.findAllByOrderByProviderNameAsc().stream()
                                        .filter(EwalletProvider::isActiveProvider)
                                        .map(EwalletProvider::getProviderName)
                                        .collect(Collectors.joining(", "))),
                        null));
    }

    private AssistantChatResponse buildWalletNotFoundResponse(String intentId, String providerCode) {
        // A known, active provider lets the app offer "Sambungkan" instead of a dead end.
        EwalletProvider linkableProvider = providerCode == null
                ? null
                : ewalletProviderRepository.findById(providerCode)
                        .filter(EwalletProvider::isActiveProvider)
                        .orElse(null);
        String targetLabel = providerCode != null
                ? providerCode
                : AssistantReplyMessageEnum.EWALLET_FALLBACK_LABEL.getTemplate();
        String replyMessage = providerCode != null
                ? AssistantReplyMessageEnum.TOPUP_WALLET_NOT_FOUND_BY_PROVIDER.format(
                        linkableProvider != null ? linkableProvider.getProviderName() : providerCode)
                : AssistantReplyMessageEnum.TOPUP_WALLET_NOT_FOUND_GENERIC.getTemplate();
        return new AssistantChatResponse(
                intentId,
                AssistantIntentTypeEnum.NOT_FOUND.name(),
                replyMessage,
                new AssistantNotFoundPayload(
                        AssistantIntentTypeEnum.NOT_FOUND.name(),
                        targetLabel,
                        linkableProvider != null ? linkableProvider.getProviderCode() : null,
                        linkableProvider != null ? linkableProvider.getProviderName() : null
                )
        );
    }

    private AssistantChatResponse buildMultipleWalletsResponse(
            String intentId,
            Long amount,
            List<EwalletAccount> matchingWallets
    ) {
        Map<String, EwalletProvider> providersByCode = loadProvidersByCode(matchingWallets);
        List<AssistantTopupBillOptionDto> walletOptions = matchingWallets.stream()
                .map(wallet -> assistantMapper.toEwalletOptionDto(
                        wallet,
                        ewalletTopupPolicyValidator.resolveEffectiveFee(providersByCode.get(wallet.getProviderCode()))
                ))
                .toList();
        return new AssistantChatResponse(
                intentId,
                AssistantIntentTypeEnum.TOPUP_BILL_MULTI.name(),
                AssistantReplyMessageEnum.TOPUP_SELECT_WALLET_PROMPT.getTemplate(),
                assistantMapper.toTopupBillMultiPayload(
                        AssistantReplyMessageEnum.TOPUP_MULTI_CATEGORY_LABEL.getTemplate(),
                        amount,
                        walletOptions
                )
        );
    }

    private AssistantChatResponse buildAmountClarificationResponse(String intentId, EwalletAccount targetWallet) {
        return new AssistantChatResponse(
                intentId,
                AssistantIntentTypeEnum.CLARIFICATION.name(),
                AssistantReplyMessageEnum.TOPUP_ASK_AMOUNT_CLARIFICATION.format(
                        targetWallet.getProviderName(), targetWallet.getPhoneNumber()
                ),
                null
        );
    }

    private List<Account> loadActiveSourceAccounts(String userId) {
        List<Account> activeSourceAccounts = accountRepository
                .findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(userId, AccountStatusEnum.ACTIVE.name());
        if (activeSourceAccounts.isEmpty()) {
            throw AssistantErrorEnum.NO_ACTIVE_SOURCE_ACCOUNT.toException();
        }
        return activeSourceAccounts;
    }

    private AssistantChatResponse buildInsufficientBalanceResponse(
            String intentId,
            Account sourceAccount,
            List<Account> activeSourceAccounts,
            BigDecimal requiredAmount
    ) {
        List<Account> alternativeSourceAccounts = activeSourceAccounts.stream()
                .filter(candidate -> !candidate.getId().equals(sourceAccount.getId())
                        && candidate.getEffectiveBalance().compareTo(requiredAmount) >= 0)
                .toList();
        long requiredTotal = requiredAmount.longValue();
        long availableBalance = sourceAccount.getEffectiveBalance().longValue();
        return new AssistantChatResponse(
                intentId,
                AssistantIntentTypeEnum.INSUFFICIENT_BALANCE.name(),
                AssistantReplyMessageEnum.TOPUP_INSUFFICIENT_BALANCE.format(
                        sourceAccount.getProductName(), IdrFormatter.formatIdr(requiredTotal)
                ),
                assistantMapper.toInsufficientBalancePayload(
                        requiredTotal, availableBalance, sourceAccount, alternativeSourceAccounts, null
                )
        );
    }

    private String createAndPersistTopupDraft(
            String userId,
            String intentId,
            EwalletAccount targetWallet,
            Account sourceAccount,
            BigDecimal requestedAmount,
            BigDecimal adminFee
    ) {
        String inquiryToken = AssistantIdPrefixEnum.EWALLET_TOKEN.getPrefix() + CryptoHashUtil.randomTokenHex(12);
        String draftId = AssistantIdPrefixEnum.EWALLET_DRAFT.getPrefix() + CryptoHashUtil.newUuid().substring(0, 12);
        OffsetDateTime createdAt = WibTimeUtil.nowWib();
        OffsetDateTime expiresAt = createdAt.plusMinutes(AssistantPolicyEnum.DRAFT_TTL_MINUTES.getValue());

        ewalletTopupDraftRepository.save(assistantMapper.toEwalletTopupDraft(
                draftId,
                CryptoHashUtil.sha256Hex(inquiryToken),
                userId,
                intentId,
                targetWallet,
                sourceAccount,
                requestedAmount,
                adminFee,
                createdAt,
                expiresAt
        ));
        return inquiryToken;
    }

    private AssistantChatResponse buildTopupDraftReadyResponse(
            String intentId,
            EwalletAccount targetWallet,
            Account sourceAccount,
            Long amount,
            BigDecimal adminFee,
            String inquiryToken
    ) {
        return new AssistantChatResponse(
                intentId,
                AssistantIntentTypeEnum.TOPUP_BILL_INTENT.name(),
                AssistantReplyMessageEnum.TOPUP_DRAFT_READY.format(
                        targetWallet.getProviderName(), targetWallet.getPhoneNumber(), IdrFormatter.formatIdr(amount)
                ),
                assistantMapper.toTopupBillPayload(targetWallet, adminFee, amount, sourceAccount, inquiryToken)
        );
    }

    /**
     * Chat aliases managed by admins (EWALLET_PROVIDERS.aliases_csv, plus code and name), so a new
     * provider or nickname works without a code change. Only an unambiguous match counts.
     */
    /** Provider named by an admin-managed alias ("dompet hijau"); empty when none or several match. */
    public Optional<String> resolveProviderFromAliases(String message) {
        if (message == null || message.isBlank()) {
            return Optional.empty();
        }
        String lower = message.toLowerCase(Locale.ROOT);
        List<String> matches = ewalletProviderRepository.findAllByOrderByProviderNameAsc().stream()
                .filter(provider -> providerTerms(provider).stream().anyMatch(term ->
                        Pattern.compile("(?<![\\p{L}\\d])" + Pattern.quote(term) + "(?![\\p{L}\\d])").matcher(lower).find()))
                .map(EwalletProvider::getProviderCode)
                .toList();
        return matches.size() == 1 ? Optional.of(matches.getFirst()) : Optional.empty();
    }

    /** "isiin gopay anakku", "gopay ke 0852...": only linked wallets can be filled, never silently swap in the user's own. */
    private static boolean targetsOtherWallet(String message, List<EwalletAccount> linkedWallets) {
        if (message == null) {
            return false;
        }
        Matcher phone = PHONE_NUMBER.matcher(message);
        if (phone.find()) {
            String number = phone.group(1).replaceAll("\\D", "");
            return linkedWallets.stream().noneMatch(wallet -> wallet.getPhoneNumber() != null
                    && wallet.getPhoneNumber().replaceAll("\\D", "").endsWith(number));
        }
        return OTHER_OWNER.matcher(message.toLowerCase(Locale.ROOT)).find();
    }

    /** Fee and limits as configured in EWALLET_PROVIDERS, for "minimal isi gopay berapa". */
    public Optional<AssistantChatResponse> describeLimits(String message) {
        String providerCode = resolveProviderFromAliases(message).orElse(null);
        Optional<AssistantChatResponse> unsupported = unsupportedProviderResponse(null, providerCode);
        if (unsupported.isPresent()) {
            return unsupported;
        }
        String limits = ewalletProviderRepository.findAllByOrderByProviderNameAsc().stream()
                .filter(EwalletProvider::isActiveProvider)
                .filter(provider -> providerCode == null || provider.getProviderCode().equals(providerCode))
                .map(provider -> AssistantReplyMessageEnum.TOPUP_LIMIT_ITEM.format(
                        provider.getProviderName(),
                        IdrFormatter.formatIdr(provider.getMinTopupAmount().longValue()),
                        IdrFormatter.formatIdr(provider.getMaxTopupAmount().longValue()),
                        IdrFormatter.formatIdr(ewalletTopupPolicyValidator.resolveEffectiveFee(provider).longValue())))
                .collect(Collectors.joining("; "));
        return limits.isEmpty() ? Optional.empty() : Optional.of(AssistantChatResponse.textOnly(null,
                AssistantIntentTypeEnum.GENERAL_HELP, AssistantReplyMessageEnum.TOPUP_LIMIT_INFO.format(limits)));
    }

    private static List<String> providerTerms(EwalletProvider provider) {
        List<String> terms = new ArrayList<>();
        if (provider.getAliasesCsv() != null) {
            terms.addAll(List.of(provider.getAliasesCsv().split(",")));
        }
        terms.add(provider.getProviderCode());
        terms.add(provider.getProviderName());
        return terms.stream()
                .filter(Objects::nonNull)
                .map(term -> term.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\d ]", "").trim())
                .filter(term -> term.length() >= 3)
                .distinct()
                .toList();
    }

    private Map<String, EwalletProvider> loadProvidersByCode(List<EwalletAccount> wallets) {
        Set<String> distinctProviderCodes = wallets.stream()
                .map(EwalletAccount::getProviderCode)
                .collect(Collectors.toSet());
        return ewalletProviderRepository.findAllById(distinctProviderCodes).stream()
                .collect(Collectors.toMap(EwalletProvider::getProviderCode, Function.identity()));
    }

    private List<EwalletAccount> resolveTargetWallets(
            String userId,
            String providerCode,
            String selectedOptionId,
            String walletLabelHint
    ) {
        if (selectedOptionId != null && !selectedOptionId.isBlank()) {
            Optional<List<EwalletAccount>> explicitlySelectedWallet = ewalletAccountRepository
                    .findByIdAndUserId(selectedOptionId.trim(), userId)
                    .filter(EwalletAccount::isLinkedAccount)
                    .map(List::of);
            if (explicitlySelectedWallet.isPresent()) {
                return explicitlySelectedWallet.get();
            }
        }
        // Only linked wallets can be topped up; an unlinked one falls to the "not linked" reply.
        List<EwalletAccount> matchingWallets = (providerCode != null
                ? ewalletAccountRepository.findByUserIdAndProviderCodeIgnoreCase(userId, providerCode)
                : ewalletAccountRepository.findByUserIdOrderByProviderCodeAsc(userId))
                .stream()
                .filter(EwalletAccount::isLinkedAccount)
                .toList();

        return filterWalletsByHint(matchingWallets, walletLabelHint);
    }

    private List<EwalletAccount> filterWalletsByHint(List<EwalletAccount> wallets, String walletLabelHint) {
        if (wallets.size() <= 1 || walletLabelHint == null) {
            return wallets;
        }
        String normalizedHint = walletLabelHint.toLowerCase(Locale.ROOT);
        List<EwalletAccount> hintedWallets = wallets.stream()
                .filter(wallet -> wallet.getLabelHint() != null
                        && wallet.getLabelHint().toLowerCase(Locale.ROOT).contains(normalizedHint))
                .toList();
        return hintedWallets.isEmpty() ? wallets : hintedWallets;
    }
}
