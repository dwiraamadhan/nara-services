package id.bni.nara.module.assistant.service;

import id.bni.nara.common.util.IdrFormatter;
import id.bni.nara.module.accounts.model.constants.AccountStatusEnum;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.assistant.ai.AiProviderRouter;
import id.bni.nara.module.assistant.ai.NluRoutingPolicy;
import id.bni.nara.module.assistant.ai.OnnxLocalNluProvider;
import id.bni.nara.module.assistant.mapper.AssistantMapper;
import id.bni.nara.module.assistant.model.constants.AssistantErrorEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentOutcomeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantReplyMessageEnum;
import id.bni.nara.module.assistant.model.dto.internal.ActiveDraft;
import id.bni.nara.module.assistant.model.dto.internal.FollowUpSlots;
import id.bni.nara.module.assistant.model.dto.internal.RecipientLookupResult;
import id.bni.nara.module.assistant.model.dto.internal.RecipientResolutionResult;
import id.bni.nara.module.assistant.model.dto.internal.SuggestedRecipient;
import id.bni.nara.module.assistant.model.dto.request.AssistantChatRequest;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.model.dto.response.AssistantDisambiguationPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantInsufficientBalancePayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantTransferPayload;
import id.bni.nara.module.assistant.parser.RecipientSlotResolver;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.support.AssistantSourceAccountSelector;
import id.bni.nara.module.assistant.validator.TransferAmountRiskEvaluator;
import id.bni.nara.module.transfers.model.constants.TransferMethodCodeEnum;
import id.bni.nara.module.transfers.model.constants.TransferStatusEnum;
import id.bni.nara.module.transfers.model.dto.response.TransferInquiryDataDto;
import id.bni.nara.module.transfers.repository.RecipientRepository;
import id.bni.nara.module.transfers.repository.TransferRepository;
import id.bni.nara.module.transfers.repository.projection.RecipientWithBankProjection;
import id.bni.nara.module.transfers.service.TransfersService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class AssistantTransferService {

    private static final String REVISION_CHANGE_DELIMITER = ", ";
    /** 1-3 digit number without a unit ("tf ke moci 200"); unit amounts are parsed before this. */
    private static final Pattern BARE_SMALL_NUMBER = Pattern.compile("(?<![\\d.,])\\b(\\d{1,3})\\b(?![.,]?\\d)");

    private final RecipientRepository recipientRepository;
    private final AccountRepository accountRepository;
    private final RecipientSlotResolver recipientSlotResolver;
    private final TransfersService transfersService;
    private final TransferAmountRiskEvaluator transferAmountRiskEvaluator;
    private final AssistantMapper assistantMapper;
    private final AiProviderRouter aiProviderRouter;
    private final TransferRepository transferRepository;

    @Autowired
    public AssistantTransferService(
            RecipientRepository recipientRepository,
            AccountRepository accountRepository,
            RecipientSlotResolver recipientSlotResolver,
            TransfersService transfersService,
            TransferAmountRiskEvaluator transferAmountRiskEvaluator,
            AssistantMapper assistantMapper,
            AiProviderRouter aiProviderRouter,
            TransferRepository transferRepository
    ) {
        this.recipientRepository = recipientRepository;
        this.accountRepository = accountRepository;
        this.recipientSlotResolver = recipientSlotResolver;
        this.transfersService = transfersService;
        this.transferAmountRiskEvaluator = transferAmountRiskEvaluator;
        this.assistantMapper = assistantMapper;
        this.aiProviderRouter = aiProviderRouter;
        this.transferRepository = transferRepository;
    }

    public AssistantTransferService(
            RecipientRepository recipientRepository,
            AccountRepository accountRepository,
            RecipientSlotResolver recipientSlotResolver,
            TransfersService transfersService,
            TransferAmountRiskEvaluator transferAmountRiskEvaluator,
            AssistantMapper assistantMapper,
            AiProviderRouter aiProviderRouter
    ) {
        this(recipientRepository, accountRepository, recipientSlotResolver, transfersService,
                transferAmountRiskEvaluator, assistantMapper, aiProviderRouter, null);
    }

    /** Fees and limits as configured in TRANSFER_METHODS, for "biaya transfer ke bank lain berapa". */
    public Optional<AssistantChatResponse> describeFees() {
        String methods = transfersService.findActiveMethods().stream()
                .map(method -> AssistantReplyMessageEnum.TRANSFER_FEE_ITEM.format(
                        // Some names already carry the fee ("Transfer BI Fast (Rp2.500)").
                        method.getMethodName().replaceFirst("\\s*\\(.*\\)$", ""),
                        method.getFeeAmount().signum() == 0 ? "gratis" : IdrFormatter.formatIdr(method.getFeeAmount().longValue()),
                        IdrFormatter.formatIdr(method.getMinAmount().longValue()),
                        IdrFormatter.formatIdr(method.getMaxAmount().longValue())))
                .collect(Collectors.joining("; "));
        return methods.isEmpty() ? Optional.empty() : Optional.of(AssistantChatResponse.textOnly(null,
                AssistantIntentTypeEnum.GENERAL_HELP, AssistantReplyMessageEnum.TRANSFER_FEE_INFO.format(methods)));
    }

    @Transactional
    public AssistantChatResponse handleTransferIntent(
            String userId,
            String intentId,
            AssistantChatRequest chatRequest,
            String recipientQuery,
            Long amount,
            BiConsumer<String, AssistantPayload> persistIntentNow
    ) {
        Optional<RecipientWithBankProjection> selectedRecipient = findExplicitlySelectedRecipient(
                userId, chatRequest.selectedOptionId()
        );
        if (selectedRecipient.isPresent()) {
            return prepareTransferDraftResponse(
                    userId,
                    intentId,
                    chatRequest.preferredSourceAccountId(),
                    selectedRecipient.get(),
                    amount,
                    persistIntentNow
            );
        }

        if (isBlank(recipientQuery) && !isPositiveAmount(amount)) {
            // "tf" alone: a reply of just "andi" then continues this transfer.
            persistIntentNow.accept(AssistantIntentOutcomeEnum.TRANSFER_AWAITING_RECIPIENT.name(), null);
            return clarificationResponse(
                    intentId,
                    AssistantReplyMessageEnum.TRANSFER_ASK_RECIPIENT_AND_AMOUNT.getTemplate()
            );
        }
        if (isBlank(recipientQuery)) {
            // Remembered for 5 minutes, so a reply of just "moci" completes this transfer.
            persistIntentNow.accept(AssistantIntentOutcomeEnum.TRANSFER_AWAITING_RECIPIENT.name(), null);
            return clarificationResponse(intentId,
                    AssistantReplyMessageEnum.TRANSFER_ASK_RECIPIENT_FOR_AMOUNT.format(IdrFormatter.formatIdr(amount)));
        }
        if (!isPositiveAmount(amount)) {
            RecipientLookupResult lookup = findRecipientMatchesWithFuzzyFallback(userId, recipientQuery, chatRequest.message());
            if (lookup.matches().isEmpty()) {
                return unknownRecipientWithoutAmount(intentId, recipientQuery, chatRequest.message(), persistIntentNow);
            }
            if (!lookup.fuzzy() && lookup.matches().size() == 1
                    && Tier0IndonesianParser.isRepeatIntent(chatRequest.message())) {
                RecipientWithBankProjection target = lookup.matches().getFirst();
                Optional<Long> repeatedAmount = findLastSuccessfulTransferAmount(userId, target);
                if (repeatedAmount.isPresent()) {
                    AssistantChatResponse draft = prepareTransferDraftResponse(
                            userId,
                            intentId,
                            chatRequest.preferredSourceAccountId(),
                            target,
                            repeatedAmount.get(),
                            persistIntentNow
                    );
                    return draft.isIntentType(AssistantIntentTypeEnum.TRANSFER_INTENT)
                            ? draft.withReplyText(AssistantReplyMessageEnum.TRANSFER_REPEAT_DRAFT_READY.format(
                                    target.getAccountHolderName(), IdrFormatter.formatIdr(repeatedAmount.get())))
                            : draft;
                }
            }
            persistIntentNow.accept(AssistantIntentOutcomeEnum.TRANSFER_AWAITING_AMOUNT.name(), null);
            return clarificationResponse(intentId, askAmountReply(recipientQuery, chatRequest.message()));
        }

        RecipientResolutionResult resolution = resolveRecipientByQuery(
                userId,
                intentId,
                recipientQuery,
                chatRequest.message(),
                amount,
                persistIntentNow, true
        );
        if (resolution.hasEarlyResponse()) {
            return resolution.earlyResponse();
        }
        if (resolution.recipient() == null) {
            return notFoundRecipientResponse(intentId, recipientQuery, persistIntentNow);
        }

        return prepareTransferDraftResponse(
                userId,
                intentId,
                chatRequest.preferredSourceAccountId(),
                resolution.recipient(),
                amount,
                persistIntentNow
        );
    }

    @Transactional
    public AssistantChatResponse handleTransferFollowUp(
            String userId,
            String intentId,
            AssistantChatRequest chatRequest,
            ActiveDraft activeDraft,
            FollowUpSlots followUpSlots,
            BiConsumer<String, AssistantPayload> persistIntentNow
    ) {
        Long updatedAmount = followUpSlots.amount() != null ? followUpSlots.amount() : activeDraft.amount();

        RecipientResolutionResult recipientResolution = resolveRecipientForFollowUp(
                userId,
                intentId,
                chatRequest,
                activeDraft,
                followUpSlots,
                updatedAmount,
                persistIntentNow
        );

        if (recipientResolution.hasEarlyResponse()) {
            return recipientResolution.earlyResponse();
        }

        RecipientWithBankProjection targetRecipient = recipientResolution.recipient();
        if (targetRecipient == null) {
            return clarificationResponse(
                    intentId, AssistantReplyMessageEnum.TRANSFER_PREVIOUS_RECIPIENT_UNAVAILABLE.getTemplate()
            );
        }

        String sourceAccountId = resolveSourceAccountIdForFollowUp(chatRequest, activeDraft, followUpSlots);
        AssistantChatResponse draftResponse = prepareTransferDraftResponse(
                userId, intentId, sourceAccountId, targetRecipient, updatedAmount, persistIntentNow
        );
        if (!draftResponse.isIntentType(AssistantIntentTypeEnum.TRANSFER_INTENT)) {
            return draftResponse;
        }

        List<String> changesSummary = buildFollowUpRevisionChanges(
                activeDraft, followUpSlots, targetRecipient, updatedAmount
        );
        String revisionReply = buildFollowUpRevisionReply(targetRecipient.getAccountHolderName(), changesSummary);
        return draftResponse.withReplyText(revisionReply);
    }

    @Transactional(readOnly = true)
    public AssistantDisambiguationPayload buildDisambiguationPayloadForSuggestions(
            String userId,
            String queryName,
            Long amount,
            List<SuggestedRecipient> suggestedRecipients
    ) {
        List<RecipientWithBankProjection> recipientProjections = suggestedRecipients.stream()
                .map(candidate -> findRecipientById(userId, candidate.id()).orElse(null))
                .filter(Objects::nonNull)
                .toList();
        return assistantMapper.toDisambiguationPayload(queryName, amount, recipientProjections);
    }

    private RecipientResolutionResult resolveRecipientForFollowUp(
            String userId,
            String intentId,
            AssistantChatRequest chatRequest,
            ActiveDraft activeDraft,
            FollowUpSlots followUpSlots,
            Long updatedAmount,
            BiConsumer<String, AssistantPayload> persistIntentNow
    ) {
        Optional<RecipientWithBankProjection> selectedRecipient = findExplicitlySelectedRecipient(
                userId, chatRequest.selectedOptionId()
        );
        if (selectedRecipient.isPresent()) {
            return RecipientResolutionResult.resolved(selectedRecipient.get());
        }

        if (followUpSlots.recipientQuery() != null) {
            boolean failOnNotFound = followUpSlots.amount() == null && followUpSlots.sourceAccount() == null;
            RecipientResolutionResult queriedResolution = resolveRecipientByQuery(
                    userId,
                    intentId,
                    followUpSlots.recipientQuery(),
                    chatRequest.message(),
                    updatedAmount,
                    persistIntentNow,
                    failOnNotFound
            );

            if (queriedResolution.hasEarlyResponse() || queriedResolution.recipient() != null) {
                return queriedResolution;
            }
        }

        return findRecipientById(userId, activeDraft.recipientId())
                .map(RecipientResolutionResult::resolved)
                .orElseGet(RecipientResolutionResult::unresolved);
    }

    private RecipientResolutionResult resolveRecipientByQuery(
            String userId,
            String intentId,
            String recipientQuery,
            String rawMessage,
            Long amount,
            BiConsumer<String, AssistantPayload> persistIntentNow,
            boolean failOnNotFound
    ) {
        RecipientLookupResult lookupResult = findRecipientMatchesWithFuzzyFallback(userId, recipientQuery, rawMessage);
        List<RecipientWithBankProjection> matchedRecipients = lookupResult.matches();

        if (!matchedRecipients.isEmpty() && lookupResult.fuzzy()) {
            return RecipientResolutionResult.earlyResponse(
                    suggestRecipients(intentId, recipientQuery, amount, matchedRecipients, persistIntentNow)
            );
        }
        if (matchedRecipients.size() > 1) {
            return RecipientResolutionResult.earlyResponse(
                    buildDisambiguationResponse(intentId, recipientQuery, amount, matchedRecipients)
            );
        }
        if (matchedRecipients.size() == 1) {
            return RecipientResolutionResult.resolved(matchedRecipients.getFirst());
        }
        if (failOnNotFound) {
            return RecipientResolutionResult.earlyResponse(notFoundRecipientResponse(intentId, recipientQuery, persistIntentNow));
        }
        return RecipientResolutionResult.unresolved();
    }

    private AssistantChatResponse prepareTransferDraftResponse(
            String userId,
            String intentId,
            String preferredSourceId,
            RecipientWithBankProjection recipient,
            Long amount,
            BiConsumer<String, AssistantPayload> persistIntentNow
    ) {
        if (!isPositiveAmount(amount)) {
            return clarificationResponse(intentId, AssistantReplyMessageEnum.TRANSFER_ASK_AMOUNT_CLARIFICATION.getTemplate());
        }

        List<Account> activeSourceAccounts = loadActiveSourceAccounts(userId);
        Account sourceAccount = AssistantSourceAccountSelector.selectPreferredOrPrimary(
                activeSourceAccounts, preferredSourceId
        );

        String bankCode = recipient.getBankCode();
        String methodCode = resolveTransferMethodCode(bankCode);
        BigDecimal requestedAmount = BigDecimal.valueOf(amount);
        BigDecimal adminFee = resolveEffectiveAdminFee(methodCode);
        BigDecimal requiredTotal = requestedAmount.add(adminFee);
        BigDecimal availableBalance = resolveAvailableBalance(sourceAccount);

        if (availableBalance.compareTo(requiredTotal) < 0) {
            return buildInsufficientBalanceResponse(
                    intentId, sourceAccount, activeSourceAccounts, recipient, amount, requiredTotal, availableBalance
            );
        }

        Optional<String> extremeWarning = transferAmountRiskEvaluator.evaluateExtremeTransferWarning(
                userId, requestedAmount
        );
        persistIntentNow.accept(AssistantIntentTypeEnum.TRANSFER_INTENT.name(), null);

        TransferInquiryDataDto inquiry = transfersService.createTransferDraft(
                userId,
                intentId,
                recipient.getId(),
                sourceAccount.getId(),
                bankCode,
                recipient.getAccountNumber(),
                recipient.getAccountHolderName(),
                methodCode,
                requestedAmount
        );
        return buildTransferDraftReadyResponse(
                intentId,
                recipient.getAccountHolderName(),
                inquiry,
                sourceAccount,
                amount,
                adminFee.longValue(),
                extremeWarning.isPresent(),
                extremeWarning.orElse(null)
        );
    }

    private Optional<Long> findLastSuccessfulTransferAmount(String userId, RecipientWithBankProjection recipient) {
        if (transferRepository == null || recipient == null) {
            return Optional.empty();
        }
        List<BigDecimal> amounts = transferRepository.findRecentSuccessfulTransferAmountsToRecipient(
                userId,
                TransferStatusEnum.SUCCESS.name(),
                recipient.getId(),
                recipient.getAccountHolderName(),
                PageRequest.of(0, 1)
        );
        if (amounts == null || amounts.isEmpty() || amounts.getFirst() == null) {
            return Optional.empty();
        }
        long val = amounts.getFirst().longValue();
        return val > 0 ? Optional.of(val) : Optional.empty();
    }

    private Optional<RecipientWithBankProjection> findExplicitlySelectedRecipient(String userId, String selectedOptionId) {
        if (isBlank(selectedOptionId)) {
            return Optional.empty();
        }
        return findRecipientById(userId, selectedOptionId.trim());
    }

    private List<Account> loadActiveSourceAccounts(String userId) {
        List<Account> activeSourceAccounts = accountRepository
                .findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(userId, AccountStatusEnum.ACTIVE.name());
        if (activeSourceAccounts.isEmpty()) {
            throw AssistantErrorEnum.NO_ACTIVE_SOURCE_ACCOUNT.toException();
        }
        return activeSourceAccounts;
    }

    private String resolveTransferMethodCode(String bankCode) {
        return transfersService.isHomeBank(bankCode)
                ? TransferMethodCodeEnum.INTERNAL.name()
                : TransferMethodCodeEnum.BI_FAST.name();
    }

    private BigDecimal resolveEffectiveAdminFee(String methodCode) {
        BigDecimal fee = transfersService.resolveMethodFee(methodCode);
        return fee != null ? fee : BigDecimal.ZERO;
    }

    private BigDecimal resolveAvailableBalance(Account account) {
        return account.getEffectiveBalance() != null ? account.getEffectiveBalance() : BigDecimal.ZERO;
    }

    private AssistantChatResponse buildInsufficientBalanceResponse(
            String intentId,
            Account sourceAccount,
            List<Account> activeSourceAccounts,
            RecipientWithBankProjection recipient,
            long amount,
            BigDecimal requiredTotal,
            BigDecimal availableBalance
    ) {
        List<Account> alternativeAccounts = activeSourceAccounts.stream()
                .filter(candidate -> !candidate.getId().equals(sourceAccount.getId())
                        && resolveAvailableBalance(candidate).compareTo(requiredTotal) >= 0)
                .toList();
        long requiredTotalAmount = requiredTotal.longValue();
        long availableBalanceAmount = availableBalance.longValue();
        AssistantInsufficientBalancePayload payload = assistantMapper.toInsufficientBalancePayload(
                requiredTotalAmount,
                availableBalanceAmount,
                sourceAccount,
                alternativeAccounts,
                assistantMapper.toTransferPendingTargetDto(recipient, amount)
        );
        return AssistantChatResponse.of(
                intentId,
                AssistantIntentTypeEnum.INSUFFICIENT_BALANCE,
                AssistantReplyMessageEnum.TRANSFER_INSUFFICIENT_BALANCE.format(
                        sourceAccount.getProductName(),
                        IdrFormatter.formatIdr(availableBalanceAmount),
                        IdrFormatter.formatIdr(requiredTotalAmount)
                ),
                payload
        );
    }

    private AssistantChatResponse buildTransferDraftReadyResponse(
            String intentId,
            String holderName,
            TransferInquiryDataDto inquiry,
            Account sourceAccount,
            long amount,
            long adminFee,
            boolean isExtremeAmount,
            String extremeWarning
    ) {
        AssistantTransferPayload payload = assistantMapper.toTransferPayload(
                inquiry, sourceAccount, amount, adminFee, isExtremeAmount, extremeWarning
        );
        return AssistantChatResponse.of(
                intentId,
                AssistantIntentTypeEnum.TRANSFER_INTENT,
                AssistantReplyMessageEnum.TRANSFER_DRAFT_READY.format(holderName),
                payload
        );
    }

    private String resolveSourceAccountIdForFollowUp(
            AssistantChatRequest chatRequest,
            ActiveDraft activeDraft,
            FollowUpSlots followUpSlots
    ) {
        if (followUpSlots.sourceAccount() != null) {
            return followUpSlots.sourceAccount().getId();
        }
        return activeDraft.sourceAccountId() != null
                ? activeDraft.sourceAccountId()
                : chatRequest.preferredSourceAccountId();
    }

    private List<String> buildFollowUpRevisionChanges(
            ActiveDraft activeDraft,
            FollowUpSlots followUpSlots,
            RecipientWithBankProjection targetRecipient,
            Long updatedAmount
    ) {
        List<String> changesSummary = new ArrayList<>();
        if (updatedAmount != null && !Objects.equals(updatedAmount, activeDraft.amount())) {
            String formattedAmount = IdrFormatter.formatIdr(updatedAmount);
            String amountChange = followUpSlots.amountNote() != null
                    ? AssistantReplyMessageEnum.TRANSFER_FOLLOWUP_AMOUNT_CHANGE_WITH_NOTE.format(
                            formattedAmount, followUpSlots.amountNote())
                    : AssistantReplyMessageEnum.TRANSFER_FOLLOWUP_AMOUNT_CHANGE.format(formattedAmount);
            changesSummary.add(amountChange);
        }
        if (!targetRecipient.getId().equals(activeDraft.recipientId())) {
            changesSummary.add(AssistantReplyMessageEnum.TRANSFER_FOLLOWUP_RECIPIENT_CHANGE.format(
                    targetRecipient.getAccountHolderName()));
        }
        if (followUpSlots.sourceAccount() != null
                && !followUpSlots.sourceAccount().getId().equals(activeDraft.sourceAccountId())) {
            changesSummary.add(AssistantReplyMessageEnum.TRANSFER_FOLLOWUP_SOURCE_CHANGE.format(
                    followUpSlots.sourceAccount().getProductName()));
        }
        return changesSummary;
    }

    private String buildFollowUpRevisionReply(String holderName, List<String> changesSummary) {
        return changesSummary.isEmpty()
                ? AssistantReplyMessageEnum.TRANSFER_DRAFT_UPDATED_DEFAULT.format(holderName)
                : AssistantReplyMessageEnum.TRANSFER_DRAFT_UPDATED_WITH_CHANGES.format(
                        String.join(REVISION_CHANGE_DELIMITER, changesSummary), holderName);
    }

    private Optional<RecipientWithBankProjection> findRecipientById(String userId, String recipientId) {
        return recipientRepository.findRecipientWithBankByIdAndUserId(recipientId, userId);
    }

    private List<RecipientWithBankProjection> findRecipientMatches(String userId, String query) {
        String searchPattern = "%" + query.toLowerCase(Locale.ROOT) + "%";
        return recipientRepository.searchActiveRecipientsWithBank(userId, searchPattern);
    }

    private RecipientLookupResult findRecipientMatchesWithFuzzyFallback(String userId, String query, String message) {
        List<RecipientWithBankProjection> exactMatches = findRecipientMatches(userId, query);
        if (!exactMatches.isEmpty()) {
            return new RecipientLookupResult(exactMatches, false);
        }
        return recipientSlotResolver.resolveAliasForUser(userId, message)
                .filter(fuzzyAlias -> !fuzzyAlias.equalsIgnoreCase(query))
                .map(fuzzyAlias -> new RecipientLookupResult(findRecipientMatches(userId, fuzzyAlias), true))
                .orElseGet(() -> new RecipientLookupResult(exactMatches, false));
    }

    private AssistantChatResponse suggestRecipients(
            String intentId,
            String typedName,
            Long amount,
            List<RecipientWithBankProjection> matchedRecipients,
            BiConsumer<String, AssistantPayload> persistIntentNow
    ) {
        AssistantDisambiguationPayload payload = assistantMapper.toDisambiguationPayload(
                typedName, amount, matchedRecipients
        );
        String reply = matchedRecipients.size() == 1
                ? AssistantReplyMessageEnum.TRANSFER_SUGGEST_SINGLE_RECIPIENT.format(
                        typedName, payload.candidates().getFirst().aliasName())
                : AssistantReplyMessageEnum.TRANSFER_SUGGEST_MULTIPLE_RECIPIENTS.format(typedName);
        persistIntentNow.accept(AssistantIntentOutcomeEnum.RECIPIENT_SUGGESTION.name(), payload);
        return AssistantChatResponse.of(intentId, AssistantIntentTypeEnum.DISAMBIGUATION, reply, payload);
    }

    private AssistantChatResponse buildDisambiguationResponse(
            String intentId,
            String recipientQuery,
            Long amount,
            List<RecipientWithBankProjection> matchedRecipients
    ) {
        AssistantDisambiguationPayload payload = assistantMapper.toDisambiguationPayload(
                recipientQuery, amount, matchedRecipients
        );
        return AssistantChatResponse.of(
                intentId,
                AssistantIntentTypeEnum.DISAMBIGUATION,
                AssistantReplyMessageEnum.TRANSFER_DISAMBIGUATION_PROMPT.format(recipientQuery),
                payload
        );
    }

    /**
     * "transfer energi", "transfer cakra": the word after the verb matches no contact, so asking for an amount
     * is pointless. The model decides only here, after the contact list has ruled out a name (a contact called
     * "Cahaya" never reaches this point, whatever the model thinks of the word).
     */
    private AssistantChatResponse unknownRecipientWithoutAmount(
            String intentId, String query, String message, BiConsumer<String, AssistantPayload> persistIntentNow) {
        boolean modelSaysOutOfScope = aiProviderRouter.onnxAnalysisForRouting(message)
                .map(OnnxLocalNluProvider.Analysis::detail)
                .filter(d -> "OUT_OF_SCOPE".equals(d.rawLabel()) && d.p1() >= NluRoutingPolicy.OOS_TRUST_P1)
                .isPresent();
        if (modelSaysOutOfScope) {
            return AssistantChatResponse.of(intentId, AssistantIntentTypeEnum.OUT_OF_SCOPE,
                    AssistantReplyMessageEnum.OUT_OF_SCOPE.getTemplate(), null);
        }
        // Remembered for 5 minutes, so "maksudnya siti" picks the transfer up with the right name.
        persistIntentNow.accept(AssistantIntentOutcomeEnum.TRANSFER_AWAITING_RECIPIENT.name(), null);
        return AssistantChatResponse.of(intentId, AssistantIntentTypeEnum.NOT_FOUND,
                AssistantReplyMessageEnum.TRANSFER_RECIPIENT_UNKNOWN_NO_AMOUNT.format(query),
                assistantMapper.toNotFoundPayload(query));
    }

    private AssistantChatResponse notFoundRecipientResponse(
            String intentId, String query, BiConsumer<String, AssistantPayload> persistIntentNow) {
        // Keeps the amount for 5 minutes, so a reply of just the correct name finishes the draft.
        persistIntentNow.accept(AssistantIntentOutcomeEnum.TRANSFER_AWAITING_RECIPIENT.name(), null);
        return AssistantChatResponse.of(
                intentId,
                AssistantIntentTypeEnum.NOT_FOUND,
                AssistantReplyMessageEnum.TRANSFER_RECIPIENT_NOT_FOUND.format(query),
                assistantMapper.toNotFoundPayload(query)
        );
    }

    /** A bare "200" could be Rp200 or Rp200.000, so NARA asks for a unit instead of guessing. */
    private static String askAmountReply(String recipientQuery, String message) {
        Matcher bare = BARE_SMALL_NUMBER.matcher(message == null ? "" : message);
        if (bare.find()) {
            String n = bare.group(1);
            return AssistantReplyMessageEnum.TRANSFER_AMOUNT_NEEDS_UNIT.format(n, recipientQuery, n, n);
        }
        return AssistantReplyMessageEnum.TRANSFER_ASK_AMOUNT_FOR_RECIPIENT.format(recipientQuery);
    }

    private AssistantChatResponse clarificationResponse(String intentId, String message) {
        return AssistantChatResponse.textOnly(intentId, AssistantIntentTypeEnum.CLARIFICATION, message);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static boolean isPositiveAmount(Long amount) {
        return amount != null && amount > 0;
    }
}
