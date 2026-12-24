package id.bni.nara.module.assistant.service;

import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.model.constants.AssistantRoutingTierEnum;
import id.bni.nara.module.assistant.model.dto.request.AssistantTopupBillInquiryRequest;
import id.bni.nara.common.util.CryptoHashUtil;
import id.bni.nara.module.assistant.ai.AiProviderRouter;
import id.bni.nara.module.assistant.model.constants.AssistantChannelEnum;
import id.bni.nara.module.assistant.model.constants.AssistantErrorDetailKeyEnum;
import id.bni.nara.module.assistant.model.constants.AssistantErrorEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIdPrefixEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantReplyMessageEnum;
import id.bni.nara.module.assistant.model.dto.internal.ResolvedChatIntent;
import id.bni.nara.module.assistant.model.dto.request.AssistantChatRequest;
import id.bni.nara.module.assistant.model.dto.request.AssistantTopupBillExecuteRequest;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.model.dto.response.AssistantPayload;
import id.bni.nara.module.assistant.model.dto.response.AssistantVoiceResponse;
import id.bni.nara.module.assistant.model.dto.response.AssistantVoiceTranscribeResponse;
import id.bni.nara.module.assistant.support.AssistantFinancialCalculator;
import id.bni.nara.module.transfers.model.dto.response.TransferReceiptDataDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

@Service
public class AssistantService {

    private final AssistantIntentResolver assistantIntentResolver;
    private final TransferFollowUpService transferFollowUpService;
    private final AssistantTransferService assistantTransferService;
    private final AssistantEwalletTopupDraftService assistantEwalletTopupDraftService;
    private final AssistantEwalletTopupService assistantEwalletTopupService;
    private final AssistantAnalyticsService assistantAnalyticsService;
    private final AssistantIntentLogService assistantIntentLogService;
    private final TransactionOperations transactionOperations;
    private final AiProviderRouter aiProviderRouter;
    private final AssistantFinancialCalculator assistantFinancialCalculator;

    @Autowired
    public AssistantService(
            AssistantIntentResolver assistantIntentResolver,
            TransferFollowUpService transferFollowUpService,
            AssistantTransferService assistantTransferService,
            AssistantEwalletTopupDraftService assistantEwalletTopupDraftService,
            AssistantEwalletTopupService assistantEwalletTopupService,
            AssistantAnalyticsService assistantAnalyticsService,
            AssistantIntentLogService assistantIntentLogService,
            TransactionOperations transactionOperations,
            AiProviderRouter aiProviderRouter,
            AssistantFinancialCalculator assistantFinancialCalculator
    ) {
        this.assistantIntentResolver = assistantIntentResolver;
        this.transferFollowUpService = transferFollowUpService;
        this.assistantTransferService = assistantTransferService;
        this.assistantEwalletTopupDraftService = assistantEwalletTopupDraftService;
        this.assistantEwalletTopupService = assistantEwalletTopupService;
        this.assistantAnalyticsService = assistantAnalyticsService;
        this.assistantIntentLogService = assistantIntentLogService;
        this.transactionOperations = transactionOperations;
        this.aiProviderRouter = aiProviderRouter;
        this.assistantFinancialCalculator = assistantFinancialCalculator;
    }

    public AssistantService(
            AssistantIntentResolver assistantIntentResolver,
            TransferFollowUpService transferFollowUpService,
            AssistantTransferService assistantTransferService,
            AssistantEwalletTopupDraftService assistantEwalletTopupDraftService,
            AssistantEwalletTopupService assistantEwalletTopupService,
            AssistantAnalyticsService assistantAnalyticsService,
            AssistantIntentLogService assistantIntentLogService,
            TransactionOperations transactionOperations,
            AiProviderRouter aiProviderRouter
    ) {
        this(
                assistantIntentResolver,
                transferFollowUpService,
                assistantTransferService,
                assistantEwalletTopupDraftService,
                assistantEwalletTopupService,
                assistantAnalyticsService,
                assistantIntentLogService,
                transactionOperations,
                aiProviderRouter,
                new AssistantFinancialCalculator(new Tier0IndonesianParser())
        );
    }

    /**
     * Resolves NLU intent outside any DB transaction so local/cloud AI calls never hold Hikari
     * connections, then opens a short transaction solely for draft writes and intent audit logging.
     */
    public AssistantChatResponse chat(String userId, AssistantChatRequest req, String inputChannel) {
        long startNs = System.nanoTime();
        ResolvedChatIntent resolved = assistantIntentResolver.resolve(userId, req);
        String intentId = generateIntentId();
        return transactionOperations.execute(
                status -> executeResolvedIntent(userId, req, inputChannel, startNs, resolved, intentId)
        );
    }

    private AssistantChatResponse executeResolvedIntent(
            String userId,
            AssistantChatRequest req,
            String inputChannel,
            long startNs,
            ResolvedChatIntent resolved,
            String intentId
    ) {
        AtomicBoolean intentAlreadyLogged = new AtomicBoolean(false);
        BiConsumer<String, AssistantPayload> persistIntentNow = (outcome, payload) -> {
            if (intentAlreadyLogged.compareAndSet(false, true)) {
                recordIntentLog(resolved, intentId, inputChannel, startNs, outcome, payload);
            }
        };

        AssistantChatResponse response = dispatchIntent(resolved, intentId, persistIntentNow);

        if (intentAlreadyLogged.compareAndSet(false, true)) {
            recordIntentLog(resolved, intentId, inputChannel, startNs, resolved.resolveOutcome(response), response.payload());
        }

        if (response.isIntentType(AssistantIntentTypeEnum.TRANSFER_INTENT)) {
            transferFollowUpService.cancelOtherSessionDrafts(userId, req.sessionId(), intentId);
        }

        return response;
    }

    // No @Transactional: STT and LLM calls must not hold a DB connection (FR-AST-05); chat() opens its own.
    public AssistantVoiceTranscribeResponse transcribeVoice(
            byte[] audioBytes,
            String filename,
            String contentType,
            Integer durationSec
    ) {
        if (audioBytes == null || audioBytes.length == 0) {
            throw AssistantErrorEnum.AUDIO_FILE_EMPTY.toException(
                    Map.of(AssistantErrorDetailKeyEnum.REASON.getKey(), "EMPTY_TRANSCRIPT"));
        }
        String transcript = aiProviderRouter.transcribeAudio(audioBytes, filename, contentType);
        if (transcript == null || transcript.isBlank()) {
            throw AssistantErrorEnum.EMPTY_TRANSCRIPT.toException(
                    Map.of(AssistantErrorDetailKeyEnum.REASON.getKey(), "EMPTY_TRANSCRIPT"));
        }
        return new AssistantVoiceTranscribeResponse(transcript.trim(), durationSec);
    }

    public AssistantVoiceResponse processVoiceOneStep(
            String userId,
            String sessionId,
            byte[] audioBytes,
            String filename,
            String contentType,
            Integer durationSec,
            String preferredSourceAccountId
    ) {
        AssistantVoiceTranscribeResponse transcribed = transcribeVoice(audioBytes, filename, contentType, durationSec);
        AssistantChatResponse chatResponse = chat(
                userId,
                new AssistantChatRequest(sessionId, transcribed.transcript(), preferredSourceAccountId, null, null),
                AssistantChannelEnum.VOICE.name()
        );
        return new AssistantVoiceResponse(transcribed.transcript(), chatResponse);
    }

    @Transactional
    public TransferReceiptDataDto executeTopupBill(
            String userId,
            String idempotencyKey,
            AssistantTopupBillExecuteRequest req,
            String sessionId,
            String ipAddress
    ) {
        return assistantEwalletTopupService.executeTopupBill(userId, idempotencyKey, req, sessionId, ipAddress);
    }

    /** Top-up form inquiry; logs an intent row because the draft table references it. */
    @Transactional
    public AssistantChatResponse inquireTopupBill(String userId, AssistantTopupBillInquiryRequest inquiryRequest) {
        long startNs = System.nanoTime();
        String intentId = generateIntentId();
        // shortcut: logged as TEXT / TIER_0 because chk_intent_channel only allows TEXT|VOICE; add FORM via a migration if analytics needs to tell them apart (session id already does).
        BiConsumer<String, AssistantPayload> persistIntentNow = (outcome, payload) ->
                assistantIntentLogService.recordIntentLog(
                        userId,
                        intentId,
                        null,
                        AssistantEwalletTopupDraftService.FORM_TOPUP_SESSION_ID,
                        AssistantChannelEnum.TEXT.name(),
                        Tier0IndonesianParser.ParsedAction.TOPUP_EWALLET.name(),
                        outcome,
                        null,
                        inquiryRequest.amount(),
                        "top-up form",
                        "FORM",
                        AssistantRoutingTierEnum.TIER_0_GATEWAY.name(),
                        Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L),
                        payload
                );
        return assistantEwalletTopupDraftService.handleFormTopupInquiry(userId, intentId, inquiryRequest, persistIntentNow);
    }

    private AssistantChatResponse dispatchIntent(
            ResolvedChatIntent resolved,
            String intentId,
            BiConsumer<String, AssistantPayload> persistIntentNow
    ) {
        if (resolved.outOfScopeDetected()) {
            return new AssistantChatResponse(
                    intentId,
                    AssistantIntentTypeEnum.OUT_OF_SCOPE.name(),
                    AssistantReplyMessageEnum.OUT_OF_SCOPE.getTemplate(),
                    null
            );
        }
        AssistantChatResponse confirmation = resolved.confirmationResponse();
        if (confirmation != null) {
            return new AssistantChatResponse(
                    intentId,
                    confirmation.intentType(),
                    confirmation.replyText(),
                    confirmation.payload()
            );
        }

        return switch (resolved.resolvedAction()) {
            case TRANSFER -> dispatchTransfer(resolved, intentId, persistIntentNow);
            case TOPUP_EWALLET -> assistantEwalletTopupDraftService.handleTopupEwalletIntent(
                    resolved.userId(), intentId, resolved.rawRequest(), resolved.ewalletProvider(),
                    resolved.ewalletHint(), resolved.resolvedAmount(), persistIntentNow);
            case MUTATION_QUERY -> AssistantAnalyticsService.needsExtraMutationInsight(resolved.message())
                    ? assistantAnalyticsService.handleMutationQuery(
                            resolved.userId(), intentId, resolved.mutationCriteria(), resolved.message())
                    : assistantAnalyticsService.handleMutationQuery(
                            resolved.userId(), intentId, resolved.mutationCriteria());
            case SPENDING_ANOMALY -> assistantAnalyticsService.handleSpendingAnomaly(resolved.userId(), intentId);
            case QUEST_PROGRESS -> AssistantAnalyticsService.needsQuestCoachHint(resolved.message())
                    ? assistantAnalyticsService.handleQuestProgress(resolved.userId(), intentId, resolved.message())
                    : assistantAnalyticsService.handleQuestProgress(resolved.userId(), intentId);
            case SPLIT_BILL -> handleSplitBill(resolved, intentId);
            case RECURRING -> staticHelpResponse(intentId, AssistantReplyMessageEnum.RECURRING_CONCEPT);
            // NAVIGATE always carries its response in the resolved intent; this is only a safe default.
            case NAVIGATE, UNKNOWN -> staticHelpResponse(intentId, AssistantReplyMessageEnum.GENERAL_HELP_DEFAULT);
        };
    }

    private AssistantChatResponse dispatchTransfer(
            ResolvedChatIntent resolved,
            String intentId,
            BiConsumer<String, AssistantPayload> persistIntentNow
    ) {
        if (resolved.followUpDraft() != null) {
            return assistantTransferService.handleTransferFollowUp(
                    resolved.userId(), intentId, resolved.effectiveRequest(),
                    resolved.followUpDraft(), resolved.followUpSlots(), persistIntentNow
            );
        }
        return assistantTransferService.handleTransferIntent(
                resolved.userId(), intentId, resolved.effectiveRequest(),
                resolved.recipientAlias(), resolved.resolvedAmount(), persistIntentNow
        );
    }

    private AssistantChatResponse handleSplitBill(ResolvedChatIntent resolved, String intentId) {
        return assistantFinancialCalculator.tryCalculateSplitBill(resolved.message())
                .map(reply -> AssistantChatResponse.textOnly(intentId, AssistantIntentTypeEnum.GENERAL_HELP, reply))
                .orElseGet(() -> staticHelpResponse(intentId, AssistantReplyMessageEnum.SPLIT_BILL_PROTOTYPE));
    }

    private AssistantChatResponse staticHelpResponse(String intentId, AssistantReplyMessageEnum replyEnum) {
        return new AssistantChatResponse(
                intentId, AssistantIntentTypeEnum.GENERAL_HELP.name(), replyEnum.getTemplate(), null
        );
    }

    private void recordIntentLog(
            ResolvedChatIntent resolved,
            String intentId,
            String inputChannel,
            long startNs,
            String outcome,
            AssistantPayload payload
    ) {
        long latencyMs = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
        assistantIntentLogService.recordIntentLog(
                resolved.userId(),
                intentId,
                resolved.parentIntentId(),
                resolved.rawRequest().sessionId(),
                inputChannel,
                resolved.resolvedAction().name(),
                outcome,
                extractedAliasFor(resolved),
                resolved.resolvedAmount(),
                resolved.message(),
                resolved.modelVersion(),
                resolved.routingTier(),
                latencyMs,
                payload
        );
    }

    /** Recipient for transfers; provider code for top-ups, so a follow-up "200rb" knows which e-wallet. */
    private String extractedAliasFor(ResolvedChatIntent resolved) {
        if (resolved.recipientAlias() != null || resolved.resolvedAction() != Tier0IndonesianParser.ParsedAction.TOPUP_EWALLET) {
            return resolved.recipientAlias();
        }
        if (resolved.ewalletProvider() != null) {
            return resolved.ewalletProvider();
        }
        // Same DB alias match the top-up handler used when Tier-0 found no provider name.
        return assistantEwalletTopupDraftService.resolveProviderFromAliases(resolved.rawRequest().message()).orElse(null);
    }

    private String generateIntentId() {
        return AssistantIdPrefixEnum.INTENT.getPrefix() + CryptoHashUtil.newUuid().substring(0, 12);
    }
}
