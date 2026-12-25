package id.bni.nara.module.assistant.service;

import id.bni.nara.common.config.PiiRedactionLoggingFilter;
import id.bni.nara.common.util.CategoryMetaCatalog;
import id.bni.nara.common.util.IndonesianNumberParser;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.assistant.ai.AiProviderRouter;
import id.bni.nara.module.assistant.ai.ExtractedNluIntent;
import id.bni.nara.module.assistant.ai.LlmNluProvider;
import id.bni.nara.module.assistant.ai.NluRoutingMode;
import id.bni.nara.module.assistant.ai.NluRoutingPolicy;
import id.bni.nara.module.assistant.ai.OnnxLocalNluProvider;
import id.bni.nara.module.assistant.ai.PromptGuardrail;
import id.bni.nara.module.assistant.model.constants.AssistantIntentOutcomeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantLlmActionEnum;
import id.bni.nara.module.assistant.model.constants.AssistantMenuShortcutEnum;
import id.bni.nara.module.assistant.model.constants.AssistantPolicyEnum;
import id.bni.nara.module.assistant.model.constants.AssistantReplyMessageEnum;
import id.bni.nara.module.assistant.model.constants.ConfirmationReplyEnum;
import id.bni.nara.module.assistant.model.constants.RoutingChoiceEnum;
import id.bni.nara.module.assistant.model.dto.internal.ActiveDraft;
import id.bni.nara.module.assistant.model.dto.internal.AssistantEdgeReply;
import id.bni.nara.module.assistant.model.dto.internal.ChatResolutionContext;
import id.bni.nara.module.assistant.model.dto.internal.FollowUpSlots;
import id.bni.nara.module.assistant.model.dto.internal.PendingSuggestion;
import id.bni.nara.module.assistant.model.dto.internal.PendingTransferSlot;
import id.bni.nara.module.assistant.model.dto.internal.RelativeAmount;
import id.bni.nara.module.assistant.model.dto.internal.ResolvedChatIntent;
import id.bni.nara.module.assistant.model.dto.internal.SuggestedRecipient;
import id.bni.nara.module.assistant.model.dto.request.AssistantChatRequest;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.model.dto.response.AssistantNavigationPayload;
import id.bni.nara.module.assistant.parser.RecipientSlotResolver;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedAction;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedMutationCriteria;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.Tier0Result;
import id.bni.nara.module.assistant.parser.TransferFollowUpParser;
import id.bni.nara.module.assistant.support.AssistantEdgeCaseHandler;
import id.bni.nara.module.assistant.support.AssistantFinancialCalculator;
import id.bni.nara.module.transactions.model.constants.LedgerCategoryCodeEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Resolves incoming assistant messages through the ordered NLU and conversational follow-up
 * pipeline: guardrail -> edge cases -> Tier-0/ONNX routing -> follow-ups -> LLM fallback.
 */
@Slf4j
@Service
public class AssistantIntentResolver {

    /** Reply that is only a number, e.g. "200" or "Rp 200": the transfer service then asks for a unit. */
    private static final Pattern BARE_NUMBER_REPLY =
            Pattern.compile("(?i)\\s*(?:rp\\.?\\s*)?\\d{1,3}\\s*(?:aja|saja|ya)?\\s*");
    /** Short reply with digits the amount parser could not read, e.g. "3000s", "50k an". */
    private static final Pattern UNREADABLE_AMOUNT = Pattern.compile("(?i)\\s*\\S{0,12}\\d\\S{0,12}(?:\\s+\\S{1,6})?\\s*");
    /** "maksudnya siti", "eh salah, ke siti", "bukan cakra, siti": the name after it answers the recipient question. */
    private static final String CORRECTION_PREFIX =
            "(?:eh\\s+|salah,?\\s+)*(?:(?:maksud(?:nya|ku|\\s+(?:saya|aku|gue|gw))?|bukan\\s+\\p{L}+,?)\\s+)?";
    /** Reply that looks like a recipient name: 1-4 words of letters, optionally after "ke". */
    private static final Pattern NAME_REPLY =
            Pattern.compile("(?i)\\s*(?:" + CORRECTION_PREFIX + ")?(?:(?:ke|buat|untuk)\\s+)?\\p{L}+(?:\\s+\\p{L}+){0,3}\\s*");
    /** Short period or category follow-up after a recent mutation query ("kalau bulan lalu?", "yang kopi aja?"). */
    private static final Pattern MUTATION_FOLLOWUP_PERIOD = Pattern.compile(
            "(?i)\\b(?:hari\\s+ini|kemarin|kemaren|minggu\\s+(?:ini|lalu|kemarin)|pekan\\s+(?:ini|lalu)"
                    + "|bulan\\s+(?:ini|lalu|kemarin)|tahun\\s+(?:ini|lalu|kemarin|\\d{4})"
                    + "|(?:7|30)\\s+hari\\s+terakhir|seminggu\\s+terakhir|sebulan\\s+terakhir|3\\s+bulan\\s+terakhir"
                    + "|januari|februari|maret|april|mei|juni|juli|agustus|september|oktober|november|desember)\\b");
    private static final Pattern MUTATION_FOLLOWUP_PREFIX = Pattern.compile(
            "(?i)^\\s*(?:kalau|kalo|kl|gimana\\s+(?:kalau|kalo)|terus|trus|nah\\s+kalau|yang|yg|khusus|buat|untuk)\\b");

    private static final Pattern FEE_OR_LIMIT = Pattern.compile(
            "\\b(?:biaya(?:nya)?|admin(?:nya)?|tarif(?:nya)?|ongkos|fee|minimal(?:nya)?|minimum|maksimal(?:nya)?|maksimum|limit(?:nya)?)\\b");
    private static final Pattern ASKS = Pattern.compile("\\b(?:berapa\\w*|kena|gratis|ada|apa|apakah|bayar)\\b|\\?");
    private static final Pattern HOW_TO = Pattern.compile("\\bcara(?:nya)?\\b");
    private static final Pattern TRANSFER_TOPIC = Pattern.compile(
            "\\b(?:transfer\\w*|kirim\\w*|tf|trf|bi\\s?-?\\s?fast|antar\\s?bank|(?:bank|beda)\\s+(?:lain|bank)|sesama\\s+bni)\\b");
    private static final Pattern TOPUP_TOPIC = Pattern.compile("\\b(?:top\\s?-?up|isi(?:\\s+ulang|\\s+saldo)?|e-?wallet|go\\s?pay|ovo|link\\s?aja)\\b");
    /** Past charges, changing a limit, vouchers and other products have their own answers. */
    private static final Pattern NOT_SERVICE_INFO = Pattern.compile(
            "\\b(?:bulan|minggu|tahun|kemarin|total|(?:ke|ter)potong|voucher|quest|misi|ubah|ganti|naik\\w*|tapcash|terminal"
                    + "|bandara|qris|taplus|tabungan|kartu|deposito|game|pulsa)\\b");

    private final Tier0IndonesianParser tier0Parser;
    private final RecipientSlotResolver recipientSlotResolver;
    private final AiProviderRouter aiProviderRouter;
    private final TransferFollowUpService transferFollowUpService;
    private final TransferFollowUpParser transferFollowUpParser;
    private final AssistantTransferService assistantTransferService;
    private final AssistantEdgeCaseHandler edgeCaseHandler;
    private final AssistantEwalletTopupDraftService assistantEwalletTopupDraftService;
    private final WondrFaqService wondrFaqService;
    private final AssistantFinancialCalculator financialCalculator;

    @Autowired
    public AssistantIntentResolver(
            Tier0IndonesianParser tier0Parser,
            RecipientSlotResolver recipientSlotResolver,
            AiProviderRouter aiProviderRouter,
            TransferFollowUpService transferFollowUpService,
            TransferFollowUpParser transferFollowUpParser,
            AssistantTransferService assistantTransferService,
            AssistantEdgeCaseHandler edgeCaseHandler,
            AssistantEwalletTopupDraftService assistantEwalletTopupDraftService,
            WondrFaqService wondrFaqService,
            AssistantFinancialCalculator financialCalculator
    ) {
        this.tier0Parser = tier0Parser;
        this.recipientSlotResolver = recipientSlotResolver;
        this.aiProviderRouter = aiProviderRouter;
        this.transferFollowUpService = transferFollowUpService;
        this.transferFollowUpParser = transferFollowUpParser;
        this.assistantTransferService = assistantTransferService;
        this.edgeCaseHandler = edgeCaseHandler;
        this.assistantEwalletTopupDraftService = assistantEwalletTopupDraftService;
        this.wondrFaqService = wondrFaqService;
        this.financialCalculator = financialCalculator;
    }

    public AssistantIntentResolver(
            Tier0IndonesianParser tier0Parser,
            RecipientSlotResolver recipientSlotResolver,
            AiProviderRouter aiProviderRouter,
            TransferFollowUpService transferFollowUpService,
            TransferFollowUpParser transferFollowUpParser,
            AssistantTransferService assistantTransferService,
            AssistantEdgeCaseHandler edgeCaseHandler,
            AssistantEwalletTopupDraftService assistantEwalletTopupDraftService
    ) {
        this(
                tier0Parser,
                recipientSlotResolver,
                aiProviderRouter,
                transferFollowUpService,
                transferFollowUpParser,
                assistantTransferService,
                edgeCaseHandler,
                assistantEwalletTopupDraftService,
                new WondrFaqService(),
                new AssistantFinancialCalculator(tier0Parser)
        );
    }

    public ResolvedChatIntent resolve(String userId, AssistantChatRequest req) {
        ChatResolutionContext context = new ChatResolutionContext(userId, req);

        if (PromptGuardrail.evaluatePreFilterRejection(context.getMessage()).isPresent()) {
            context.applyGuardrailRejection();
            return context.toResolvedIntent();
        }

        Optional<AssistantEdgeReply> edge = edgeCaseHandler.tryHandle(userId, req, context.getMessage());
        if (edge.isPresent()) {
            context.applyEdgeReply(edge.get());
            return context.toResolvedIntent();
        }

        Optional<ChatResolutionContext> routingChoice = resolveRoutingChoice(context);
        if (routingChoice.isPresent()) {
            return routingChoice.get().toResolvedIntent();
        }

        resolveServiceInfo(context);
        if (context.getConfirmationResponse() != null) {
            return context.toResolvedIntent();
        }

        applyTier0AndOnnxRouting(context);
        resolvePendingSuggestionConfirmation(context);
        resolveActiveDraftFollowUp(context);
        askRoutingClarification(context);
        resolvePendingTransferSlot(context);
        resolveRecentMutationFollowUp(context);
        resolveDeterministicCalculator(context);
        resolveEducationalFaqBeforeMenu(context);
        resolveMenuShortcut(context);
        resolveFallbackFaq(context);
        resolveLlmFallback(context);
        return context.toResolvedIntent();
    }

    /**
     * Questions about the service itself: "biaya transfer ke bank lain berapa", "minimal isi gopay berapa",
     * "cara transfer gimana". They hold a transfer or top-up word, so without this they would start a draft.
     */
    private void resolveServiceInfo(ChatResolutionContext context) {
        String normalized = tier0Parser.normalizeTypos(context.getMessage());
        if (context.hasSelectedOption() || normalized == null || tier0Parser.parseIndonesianAmount(normalized) != null
                || NOT_SERVICE_INFO.matcher(normalized).find()) {
            return;
        }
        boolean aboutTopup = TOPUP_TOPIC.matcher(normalized).find();
        if (!aboutTopup && !TRANSFER_TOPIC.matcher(normalized).find()) {
            return;
        }
        if (FEE_OR_LIMIT.matcher(normalized).find() && ASKS.matcher(normalized).find()) {
            (aboutTopup ? assistantEwalletTopupDraftService.describeLimits(normalized) : assistantTransferService.describeFees())
                    .ifPresent(context::applyMenuShortcut);
        } else if (HOW_TO.matcher(normalized).find()) {
            wondrFaqService.findAnswerResponse(normalized).ifPresent(context::applyMenuShortcut);
        }
    }

    private void applyTier0AndOnnxRouting(ChatResolutionContext context) {
        Tier0Result tier0 = tier0Parser.parse(context.getMessage());
        context.applyTier0(tier0);

        if (context.getResolvedAction() == ParsedAction.UNKNOWN || context.isSingleWord()) {
            return;
        }

        Optional<OnnxLocalNluProvider.Analysis> analysis = aiProviderRouter.onnxAnalysisForRouting(context.getMessage());
        if (analysis.isEmpty()) {
            return;
        }

        var detail = analysis.get().detail();
        NluRoutingPolicy.Decision decision = NluRoutingPolicy.decide(withAdminAliasProvider(tier0, context.getMessage()), detail);
        if (!decision.changesRouting()) {
            return;
        }

        NluRoutingMode mode = aiProviderRouter.onnxRoutingMode();
        log.warn("NLU_ROUTING_DISAGREEMENT mode={} tier0={} model={} p1={} margin={} decision={} msg=\"{}\"",
                mode.name().toLowerCase(Locale.ROOT), tier0.action(), detail.gatedLabel(),
                String.format("%.3f", detail.p1()), String.format("%.3f", detail.margin()),
                decision.reason(), PiiRedactionLoggingFilter.redact(context.getMessage()));

        if (mode == NluRoutingMode.ASK && NluRoutingPolicy.needsUserChoice(tier0.action(), decision)) {
            context.proposeRoutingAlternative(decision.action());
            return;
        }
        if (mode == NluRoutingMode.ASK && decision.outcome() == NluRoutingPolicy.Outcome.REJECT_OUT_OF_SCOPE) {
            // The keyword hit is dropped and the message goes on as if Tier-0 had found nothing, so draft
            // follow-ups, FAQ and menus still get their turn before "out of scope".
            context.applyTier0(tier0Parser.slotsFor(ParsedAction.UNKNOWN, context.getMessage()));
            return;
        }
        if (mode != NluRoutingMode.ENFORCE && mode != NluRoutingMode.ASK) {
            return;
        }
        if (decision.outcome() == NluRoutingPolicy.Outcome.REJECT_OUT_OF_SCOPE) {
            context.applyOnnxOutOfScope();
            return;
        }

        Tier0Result reread = tier0Parser.slotsFor(decision.action(), context.getMessage());
        String resolvedAlias = resolveTransferAliasIfMissing(context.getUserId(), context.getMessage(), decision.action(), reread.recipientAlias());
        context.applyOnnxEnforceOverride(decision.action(), reread, resolvedAlias);
    }

    /** Parser and model read different banking intents: ask instead of guessing (mode ASK). */
    private void askRoutingClarification(ChatResolutionContext context) {
        if (!context.canAskRoutingClarification()) {
            return;
        }
        Optional<RoutingChoiceEnum> parserChoice = RoutingChoiceEnum.of(context.getResolvedAction());
        Optional<RoutingChoiceEnum> modelChoice = RoutingChoiceEnum.of(context.getRoutingAlternative());
        if (parserChoice.isEmpty() || modelChoice.isEmpty()) {
            return;
        }
        context.applyRoutingClarification(AssistantChatResponse.textOnly(null, AssistantIntentTypeEnum.CLARIFICATION,
                AssistantReplyMessageEnum.ROUTING_CLARIFICATION.format(
                        parserChoice.get().getLabel(), modelChoice.get().getLabel(),
                        parserChoice.get().getKeyword(), modelChoice.get().getKeyword())));
    }

    /**
     * "mutasi" after "Maksud kamu mau transfer uang atau lihat mutasi?": answers the earlier message with that
     * intent. Money still only moves through a draft, Konfirmasi and PIN. Any other reply is a new message.
     */
    private Optional<ChatResolutionContext> resolveRoutingChoice(ChatResolutionContext context) {
        Optional<RoutingChoiceEnum> choice = RoutingChoiceEnum.matchReply(context.getMessage());
        if (choice.isEmpty() || context.hasSelectedOption()) {
            return Optional.empty();
        }
        AssistantChatRequest reply = context.getRawRequest();
        return transferFollowUpService.findPendingRoutingQuestion(context.getUserId(), reply.sessionId())
                .map(original -> {
                    // Continue as if the earlier message arrived now, so handlers and the log see its full text.
                    ChatResolutionContext earlier = new ChatResolutionContext(context.getUserId(), new AssistantChatRequest(
                            reply.sessionId(), original, reply.preferredSourceAccountId(), null, null));
                    Tier0Result slots = withAdminAliasProvider(
                            tier0Parser.slotsFor(choice.get().getAction(), original), original);
                    earlier.applyRoutingChoice(slots, resolveTransferAliasIfMissing(
                            context.getUserId(), original, slots.action(), slots.recipientAlias()));
                    return earlier;
                });
    }

    private void resolvePendingSuggestionConfirmation(ChatResolutionContext context) {
        if (!context.canAttemptPendingSuggestion()) {
            return;
        }
        String sessionId = context.getRawRequest().sessionId();
        transferFollowUpService.findPendingSuggestion(context.getUserId(), sessionId)
                .ifPresent(pendingSuggestion -> applyPendingSuggestionResolution(context, pendingSuggestion));
    }

    private void applyPendingSuggestionResolution(
            ChatResolutionContext context,
            PendingSuggestion pendingSuggestion
    ) {
        ConfirmationReplyEnum confirmationReply = transferFollowUpParser.classifyReply(context.getMessage());
        Optional<SuggestedRecipient> selectedRecipient =
                findMatchingSuggestedRecipient(context, pendingSuggestion, confirmationReply);

        if (selectedRecipient.isPresent()) {
            applySelectedSuggestedRecipient(context, pendingSuggestion, selectedRecipient.get());
            return;
        }

        switch (confirmationReply) {
            case NO -> context.applyConfirmationClarification(new AssistantChatResponse(
                    null,
                    AssistantIntentTypeEnum.CLARIFICATION.name(),
                    AssistantReplyMessageEnum.SUGGESTION_REJECTED_CLARIFICATION.getTemplate(),
                    null
            ));
            case YES -> context.applyConfirmationDisambiguation(
                    pendingSuggestion.amount(),
                    pendingSuggestion.queryName(),
                    buildSuggestionDisambiguationResponse(context.getUserId(), pendingSuggestion)
            );
            case NONE -> {
                // Keep context unchanged so subsequent follow-up or LLM fallback stages can interpret the message.
            }
        }
    }

    private void applySelectedSuggestedRecipient(
            ChatResolutionContext context,
            PendingSuggestion pendingSuggestion,
            SuggestedRecipient selectedRecipient
    ) {
        String sessionId = context.getRawRequest().sessionId();
        AssistantChatRequest requestWithSelectedRecipient = new AssistantChatRequest(
                sessionId,
                context.getRawRequest().message(),
                context.getRawRequest().preferredSourceAccountId(),
                selectedRecipient.id(),
                context.getRawRequest().intentHint()
        );
        ActiveDraft activeDraft =
                transferFollowUpService.findActiveDraft(context.getUserId(), sessionId).orElse(null);
        context.applySelectedSuggestion(
                requestWithSelectedRecipient,
                pendingSuggestion.amount(),
                selectedRecipient.displayName(),
                activeDraft
        );
    }

    private AssistantChatResponse buildSuggestionDisambiguationResponse(
            String userId,
            PendingSuggestion pendingSuggestion
    ) {
        return new AssistantChatResponse(
                null,
                AssistantIntentTypeEnum.DISAMBIGUATION.name(),
                AssistantReplyMessageEnum.SUGGESTION_MULTIPLE_DISAMBIGUATION.format(pendingSuggestion.queryName()),
                assistantTransferService.buildDisambiguationPayloadForSuggestions(
                        userId,
                        pendingSuggestion.queryName(),
                        pendingSuggestion.amount(),
                        pendingSuggestion.candidates()
                )
        );
    }

    private Optional<SuggestedRecipient> findMatchingSuggestedRecipient(
            ChatResolutionContext context,
            PendingSuggestion pendingSuggestion,
            ConfirmationReplyEnum confirmationReply
    ) {
        return findRecipientBySelectedOption(context, pendingSuggestion)
                .or(() -> findSingleConfirmedRecipient(pendingSuggestion, confirmationReply))
                .or(() -> findRecipientMentionedByName(context, pendingSuggestion, confirmationReply));
    }

    private Optional<SuggestedRecipient> findRecipientBySelectedOption(
            ChatResolutionContext context,
            PendingSuggestion pendingSuggestion
    ) {
        if (!context.hasSelectedOption()) {
            return Optional.empty();
        }
        String selectedOptionId = context.getRawRequest().selectedOptionId().trim();
        return pendingSuggestion.candidates().stream()
                .filter(candidate -> candidate.id().equals(selectedOptionId))
                .findFirst();
    }

    private Optional<SuggestedRecipient> findSingleConfirmedRecipient(
            PendingSuggestion pendingSuggestion,
            ConfirmationReplyEnum confirmationReply
    ) {
        if (confirmationReply != ConfirmationReplyEnum.YES
                || pendingSuggestion.candidates().size() != 1) {
            return Optional.empty();
        }
        return Optional.of(pendingSuggestion.candidates().getFirst());
    }

    private Optional<SuggestedRecipient> findRecipientMentionedByName(
            ChatResolutionContext context,
            PendingSuggestion pendingSuggestion,
            ConfirmationReplyEnum confirmationReply
    ) {
        if (confirmationReply == ConfirmationReplyEnum.NO) {
            return Optional.empty();
        }
        return transferFollowUpParser.pickCandidateByName(context.getMessage(), pendingSuggestion.candidates());
    }

    private void resolveActiveDraftFollowUp(ChatResolutionContext context) {
        if (!context.canAttemptActiveDraftFollowUp()) {
            return;
        }
        String sessionId = context.getRawRequest().sessionId();
        transferFollowUpService.findActiveDraft(context.getUserId(), sessionId)
                .ifPresent(activeDraft -> applyActiveDraftFollowUp(context, activeDraft));
    }

    private void applyActiveDraftFollowUp(
            ChatResolutionContext context,
            ActiveDraft activeDraft
    ) {
        Optional<RelativeAmount> relativeAmountAdjustment =
                transferFollowUpParser.parseRelativeAmount(context.getMessage(), activeDraft.amount());

        Optional<String> invalidAdjustmentNote = relativeAmountAdjustment
                .filter(adjustment -> !adjustment.valid())
                .map(RelativeAmount::note);
        if (invalidAdjustmentNote.isPresent()) {
            context.applyConfirmationClarification(buildInvalidRelativeAmountResponse(invalidAdjustmentNote.get()));
            return;
        }

        FollowUpSlots extractedSlots =
                extractAdjustedFollowUpSlots(context, relativeAmountAdjustment);
        if (extractedSlots.isEmpty()
                || shouldDeferToNonTransferIntent(context, relativeAmountAdjustment.isPresent())) {
            return;
        }

        context.applyActiveDraftRevision(activeDraft, extractedSlots);
    }

    private AssistantChatResponse buildInvalidRelativeAmountResponse(String adjustmentNote) {
        return new AssistantChatResponse(
                null,
                AssistantIntentTypeEnum.CLARIFICATION.name(),
                AssistantReplyMessageEnum.INVALID_RELATIVE_AMOUNT_CLARIFICATION.format(adjustmentNote),
                null
        );
    }

    private FollowUpSlots extractAdjustedFollowUpSlots(
            ChatResolutionContext context,
            Optional<RelativeAmount> relativeAmountAdjustment
    ) {
        FollowUpSlots extractedSlots =
                transferFollowUpService.extractSlots(context.getUserId(), context.getMessage());
        return relativeAmountAdjustment
                .map(extractedSlots::withRelativeAmount)
                .orElse(extractedSlots);
    }

    private boolean shouldDeferToNonTransferIntent(
            ChatResolutionContext context,
            boolean hasRelativeAmountRevision
    ) {
        if (context.getResolvedAction() != ParsedAction.UNKNOWN
                || hasRelativeAmountRevision
                || transferFollowUpParser.isBareAmountRevision(context.getMessage())) {
            return false;
        }
        return isConfidentNonTransferIntent(context);
    }

    private boolean isConfidentNonTransferIntent(ChatResolutionContext context) {
        double minConfidence = AssistantPolicyEnum.LLM_MIN_CONFIDENCE_PERCENT.asPercentRate();
        return getOrFetchLlmIntent(context)
                .filter(extractedIntent -> extractedIntent.confidence() >= minConfidence)
                .map(extractedIntent -> AssistantLlmActionEnum.toParsedAction(extractedIntent.action()))
                .filter(llmAction -> llmAction != ParsedAction.TRANSFER && llmAction != ParsedAction.UNKNOWN)
                .isPresent();
    }

    /**
     * Completes a transfer NARA just asked about: after "Nominal transfer ke moci berapa?" a reply of
     * "200rb" (or a bare "200", which gets the unit question again) continues with moci; after
     * "Mau transfer Rp200.000 ke siapa?" a short name reply continues with that amount.
     */
    private void resolvePendingTransferSlot(ChatResolutionContext context) {
        if (!context.canAttemptMenuShortcut()) {
            return;
        }
        Optional<PendingTransferSlot> pending =
                transferFollowUpService.findPendingTransferSlot(context.getUserId(), context.getRawRequest().sessionId());
        if (pending.isEmpty()) {
            return;
        }
        String message = context.getMessage();
        if (pending.get().awaiting() == AssistantIntentOutcomeEnum.TOPUP_AWAITING_AMOUNT) {
            if (context.getResolvedAmount() != null || BARE_NUMBER_REPLY.matcher(message).matches()
                    || UNREADABLE_AMOUNT.matcher(message).matches()) {
                context.applyPendingTopupSlot(pending.get().recipientAlias(), context.getResolvedAmount());
            }
            return;
        }
        String namedRecipient = tier0Parser.extractRecipientQuery(message);
        if (pending.get().awaiting() == AssistantIntentOutcomeEnum.TRANSFER_AWAITING_AMOUNT) {
            // An unreadable amount ("3000s") keeps the recipient: the null amount asks for it again.
            boolean answersAmount = context.getResolvedAmount() != null || BARE_NUMBER_REPLY.matcher(message).matches()
                    || (namedRecipient == null && UNREADABLE_AMOUNT.matcher(message).matches());
            if (answersAmount) {
                context.applyPendingTransferSlot(
                        namedRecipient != null ? namedRecipient : pending.get().recipientAlias(),
                        context.getResolvedAmount());
            }
            return;
        }
        boolean answersRecipient = context.getResolvedAmount() == null
                && NAME_REPLY.matcher(message).matches()
                && transferFollowUpParser.classifyReply(message) == ConfirmationReplyEnum.NONE
                && AssistantMenuShortcutEnum.match(message).isEmpty();
        if (answersRecipient) {
            String recipient = namedRecipient != null ? namedRecipient
                    : message.trim().replaceFirst("(?i)^(?:" + CORRECTION_PREFIX + ")?(?:ke|buat|untuk)?\\s*", "");
            context.applyPendingTransferSlot(recipient.trim(), pending.get().amount());
        }
    }

    /**
     * Tier-0 only knows GoPay/OVO/LinkAja; an e-wallet from EWALLET_PROVIDERS (active or not, e.g. "isi dana")
     * also makes a complete top-up, so the model cannot reject it before the "not supported yet" reply.
     */
    private Tier0Result withAdminAliasProvider(Tier0Result tier0, String message) {
        if (tier0.action() != ParsedAction.TOPUP_EWALLET || tier0.ewalletProvider() != null) {
            return tier0;
        }
        return assistantEwalletTopupDraftService.resolveProviderFromAliases(message)
                .map(code -> new Tier0Result(tier0.action(), tier0.amount(), tier0.recipientAlias(), code,
                        tier0.ewalletHint(), tier0.mutationCriteria()))
                .orElse(tier0);
    }

    /**
     * Multi-turn analytics follow-up: within 5 minutes of a MUTATION_QUERY, short modifiers like
     * "kalau bulan lalu?" or "yang kopi aja?" inherit the previous turn's category/period deterministically.
     */
    private void resolveRecentMutationFollowUp(ChatResolutionContext context) {
        if (!context.canAttemptMenuShortcut()) {
            return;
        }
        String normalized = tier0Parser.normalizeTypos(context.getMessage());
        if (normalized.split("\\s+").length > 8) {
            return;
        }
        boolean mentionsPeriod = MUTATION_FOLLOWUP_PERIOD.matcher(normalized).find();
        ParsedMutationCriteria current = tier0Parser.parseMutationCriteria(normalized);
        boolean mentionsCategoryOrKeyword = current.categoryCode() != null
                || current.keywordFilter() != null
                || current.isIncomeQuery();
        boolean hasFollowUpPrefix = MUTATION_FOLLOWUP_PREFIX.matcher(normalized).find();
        if (!mentionsPeriod && !(mentionsCategoryOrKeyword && hasFollowUpPrefix)) {
            return;
        }

        Optional<String> recentMutation = transferFollowUpService.findRecentMutationMessage(
                context.getUserId(), context.getRawRequest().sessionId()
        );
        if (recentMutation.isEmpty()) {
            return;
        }

        ParsedMutationCriteria previous = tier0Parser.parseMutationCriteria(
                tier0Parser.normalizeTypos(recentMutation.get())
        );
        String period = mentionsPeriod ? current.period() : previous.period();
        String periodLabel = mentionsPeriod ? current.periodLabel() : previous.periodLabel();
        var startInclusive = mentionsPeriod ? current.startInclusive() : previous.startInclusive();
        var endExclusive = mentionsPeriod ? current.endExclusive() : previous.endExclusive();

        String categoryCode = mentionsCategoryOrKeyword ? current.categoryCode() : previous.categoryCode();
        String categoryLabel = mentionsCategoryOrKeyword ? current.categoryLabel() : previous.categoryLabel();
        String keywordFilter = mentionsCategoryOrKeyword ? current.keywordFilter() : previous.keywordFilter();
        boolean isIncome = mentionsCategoryOrKeyword ? current.isIncomeQuery() : previous.isIncomeQuery();

        context.applyMutationFollowUp(new ParsedMutationCriteria(
                period, periodLabel, categoryCode, categoryLabel, keywordFilter, isIncome, startInclusive, endExclusive
        ));
    }

    /** Deterministic savings target simulation when Tier-0 has not matched an active banking action. */
    private void resolveDeterministicCalculator(ChatResolutionContext context) {
        if (!context.canAttemptMenuShortcut()) {
            return;
        }
        financialCalculator.tryCalculateSavingsSimulation(context.getMessage())
                .ifPresent(reply -> context.applyMenuShortcut(
                        AssistantChatResponse.textOnly(null, AssistantIntentTypeEnum.GENERAL_HELP, reply)
                ));
    }

    /** Educational BNI/wondr FAQ questions take precedence over bare menu-shortcut replies so the user gets an answer + shortcut button. */
    private void resolveEducationalFaqBeforeMenu(ChatResolutionContext context) {
        if (!context.canAttemptMenuShortcut() || !wondrFaqService.isEducationalQuestion(context.getMessage())) {
            return;
        }
        wondrFaqService.findAnswerResponse(context.getMessage())
                .ifPresent(context::applyMenuShortcut);
    }

    /** Product/feature FAQ fallback when no menu shortcut matched (e.g. "taplus muda" or "bni call"). */
    private void resolveFallbackFaq(ChatResolutionContext context) {
        if (!context.canAttemptMenuShortcut()) {
            return;
        }
        wondrFaqService.findAnswerResponse(context.getMessage())
                .ifPresent(context::applyMenuShortcut);
    }

    /** "Where is X?": point to an existing screen deterministically instead of asking the LLM. */
    private void resolveMenuShortcut(ChatResolutionContext context) {
        if (!context.canAttemptMenuShortcut()) {
            return;
        }
        List<AssistantMenuShortcutEnum> matches = AssistantMenuShortcutEnum.match(context.getMessage());
        if (matches.isEmpty()) {
            return;
        }
        List<AssistantNavigationPayload.Shortcut> buttons = matches.stream()
                .filter(AssistantMenuShortcutEnum::isAvailable)
                .limit(3)
                .map(menu -> new AssistantNavigationPayload.Shortcut(menu.name(), menu.getLabel()))
                .toList();
        List<String> unavailable = matches.stream()
                .filter(menu -> !menu.isAvailable())
                .map(AssistantMenuShortcutEnum::getLabel)
                .toList();

        StringBuilder reply = new StringBuilder();
        if (!buttons.isEmpty()) {
            reply.append(AssistantReplyMessageEnum.MENU_SHORTCUT_FOUND.getTemplate());
        }
        if (!unavailable.isEmpty()) {
            if (!reply.isEmpty()) {
                reply.append(' ');
            }
            reply.append(AssistantReplyMessageEnum.MENU_SHORTCUT_UNAVAILABLE.format(String.join(", ", unavailable)));
            if (buttons.isEmpty()) {
                reply.append(' ').append(AssistantReplyMessageEnum.MENU_SHORTCUT_UNAVAILABLE_HINT.getTemplate());
            }
        }
        AssistantNavigationPayload payload = buttons.isEmpty()
                ? null
                : new AssistantNavigationPayload(AssistantIntentTypeEnum.NAVIGATION.name(), buttons);
        context.applyMenuShortcut(AssistantChatResponse.of(
                null, AssistantIntentTypeEnum.NAVIGATION, reply.toString(), payload));
    }

    private void resolveLlmFallback(ChatResolutionContext context) {
        if (!context.canAttemptLlmFallback()) {
            return;
        }

        Optional<ExtractedNluIntent> extractedIntentOpt = getOrFetchLlmIntent(context);
        if (extractedIntentOpt.isEmpty()) {
            return;
        }

        ExtractedNluIntent extractedIntent = extractedIntentOpt.get();
        if (AssistantIntentTypeEnum.OUT_OF_SCOPE.name().equalsIgnoreCase(extractedIntent.action())) {
            context.applyLlmOutOfScope(context.getCachedLlmProviderId());
            return;
        }

        double minConfidence = AssistantPolicyEnum.LLM_MIN_CONFIDENCE_PERCENT.asPercentRate();
        if (extractedIntent.confidence() < minConfidence) {
            return;
        }

        ParsedAction resolvedAction = AssistantLlmActionEnum.toParsedAction(extractedIntent.action());
        String recipientAlias = context.getRecipientAlias() != null
                ? context.getRecipientAlias()
                : extractedIntent.recipientAlias();
        recipientAlias = resolveTransferAliasIfMissing(
                context.getUserId(), context.getMessage(), resolvedAction, recipientAlias
        );
        ParsedMutationCriteria resolvedCriteria =
                resolveLlmMutationCriteria(context, resolvedAction, extractedIntent);

        context.applyLlmIntent(
                context.getCachedLlmProviderId(),
                resolvedAction,
                extractedIntent,
                recipientAlias,
                resolvedCriteria
        );
    }

    private Optional<ExtractedNluIntent> getOrFetchLlmIntent(ChatResolutionContext context) {
        if (!context.hasCachedLlmIntent()) {
            LlmNluProvider activeProvider = aiProviderRouter.activeLlmProvider();
            context.cacheLlmResult(activeProvider.providerId(), activeProvider.extractIntent(context.getMessage())
                    .map(intent -> sanitizeLlmIntent(intent, context.getMessage())));
        }
        return context.getCachedLlmIntent();
    }

    /**
     * LLM output is untrusted: drop a period that is not YYYY-MM, a category outside the catalog, and an
     * amount when the message itself contains no amount phrase (a hallucinated number must never reach a draft).
     */
    private ExtractedNluIntent sanitizeLlmIntent(ExtractedNluIntent intent, String message) {
        String period = isValidPeriod(intent.period()) ? intent.period() : null;
        String categoryCode = CategoryMetaCatalog.isKnown(intent.categoryCode())
                ? intent.categoryCode().toUpperCase(Locale.ROOT) : null;
        Long amount = IndonesianNumberParser.findAmountSpans(message).isEmpty() ? null : intent.amount();
        return new ExtractedNluIntent(intent.action(), intent.recipientAlias(), amount, intent.ewalletProvider(),
                intent.ewalletHint(), categoryCode, period, intent.keywordFilter(), intent.confidence());
    }

    private static boolean isValidPeriod(String period) {
        if (period == null) {
            return false;
        }
        try {
            YearMonth.parse(period);
            return true;
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    private String resolveTransferAliasIfMissing(
            String userId,
            String message,
            ParsedAction action,
            String currentAlias
    ) {
        if (action == ParsedAction.TRANSFER && (currentAlias == null || currentAlias.isBlank())) {
            return recipientSlotResolver.resolveAliasForUser(userId, message).orElse(null);
        }
        return currentAlias;
    }

    private ParsedMutationCriteria resolveLlmMutationCriteria(
            ChatResolutionContext context,
            ParsedAction action,
            ExtractedNluIntent extractedIntent
    ) {
        if (action != ParsedAction.MUTATION_QUERY || context.getMutationCriteria() != null) {
            return context.getMutationCriteria();
        }
        ParsedMutationCriteria local = tier0Parser.parseMutationCriteria(tier0Parser.normalizeTypos(context.getMessage()));
        boolean localHasFilter = local.categoryCode() != null || local.keywordFilter() != null;
        if (local.hasDateRange() || local.isIncomeQuery() || (localHasFilter && extractedIntent.period() == null)) {
            return local;
        }
        if (localHasFilter) {
            return new ParsedMutationCriteria(extractedIntent.period(), WibTimeUtil.formatMonthLabel(extractedIntent.period()),
                    local.categoryCode(), local.categoryLabel(), local.keywordFilter(), false);
        }
        String period = extractedIntent.period() != null ? extractedIntent.period() : WibTimeUtil.currentPeriodYm();
        String categoryName = extractedIntent.categoryCode() != null
                ? CategoryMetaCatalog.get(extractedIntent.categoryCode()).name()
                : AssistantReplyMessageEnum.ALL_EXPENSES_LABEL.getTemplate();
        return new ParsedMutationCriteria(
                period,
                WibTimeUtil.formatMonthLabel(period),
                extractedIntent.categoryCode(),
                categoryName,
                extractedIntent.keywordFilter(),
                LedgerCategoryCodeEnum.SALARY.name().equals(extractedIntent.categoryCode())
        );
    }
}
