package id.bni.nara.module.assistant.service;

import id.bni.nara.module.accounts.model.constants.AccountStatusEnum;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.assistant.mapper.AssistantMapper;
import id.bni.nara.module.assistant.model.constants.AssistantIntentOutcomeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.dto.internal.ActiveDraft;
import id.bni.nara.module.assistant.model.dto.internal.FollowUpSlots;
import id.bni.nara.module.assistant.model.dto.internal.PendingSuggestion;
import id.bni.nara.module.assistant.model.dto.internal.PendingTransferSlot;
import id.bni.nara.module.assistant.model.dto.internal.SuggestedRecipient;
import id.bni.nara.module.assistant.parser.TransferFollowUpParser;
import id.bni.nara.module.assistant.repository.AssistantIntentLogRepository;
import id.bni.nara.module.assistant.repository.projection.LatestSessionIntentProjection;
import id.bni.nara.module.transfers.repository.TransferDraftRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Stateful session-context service for multi-turn assistant transfers:
 * recovers pending suggestions and active drafts from the database, manages draft cancellation,
 * and loads active accounts for follow-up slot extraction.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransferFollowUpService {

    private static final String JSON_FIELD_ID = "id";
    private static final String JSON_FIELD_ALIAS_NAME = "aliasName";
    private static final String JSON_FIELD_ACCOUNT_HOLDER_NAME = "accountHolderName";

    private final AssistantIntentLogRepository assistantIntentLogRepository;
    private final TransferDraftRepository transferDraftRepository;
    private final AccountRepository accountRepository;
    private final TransferFollowUpParser transferFollowUpParser;
    private final AssistantMapper assistantMapper;
    private final ObjectMapper objectMapper;

    /**
     * The recipient suggestion the user is answering right now: only when the session's most recent
     * intent was a {@link AssistantIntentOutcomeEnum#RECIPIENT_SUGGESTION} logged within the last 5 minutes.
     */
    @Transactional(readOnly = true)
    public Optional<PendingSuggestion> findPendingSuggestion(String userId, String sessionId) {
        if (isInvalidSessionContext(userId, sessionId)) {
            return Optional.empty();
        }
        return assistantIntentLogRepository.findLatestByUserIdAndSessionId(userId, sessionId)
                .filter(row -> AssistantIntentOutcomeEnum.RECIPIENT_SUGGESTION.name().equals(row.getOutcomeCode())
                        && row.isFreshFlag())
                .flatMap(this::buildPendingSuggestionIfCandidatesPresent);
    }

    /**
     * Transfer still waiting for its amount or recipient in this session: the latest intent was a
     * {@link AssistantIntentOutcomeEnum#TRANSFER_AWAITING_AMOUNT} or
     * {@link AssistantIntentOutcomeEnum#TRANSFER_AWAITING_RECIPIENT} logged within the last 5 minutes.
     */
    @Transactional(readOnly = true)
    public Optional<PendingTransferSlot> findPendingTransferSlot(String userId, String sessionId) {
        if (isInvalidSessionContext(userId, sessionId)) {
            return Optional.empty();
        }
        return assistantIntentLogRepository.findLatestByUserIdAndSessionId(userId, sessionId)
                .filter(LatestSessionIntentProjection::isFreshFlag)
                .flatMap(row -> {
                    if (AssistantIntentOutcomeEnum.TRANSFER_AWAITING_AMOUNT.name().equals(row.getOutcomeCode())
                            && row.getExtractedAlias() != null) {
                        return Optional.of(new PendingTransferSlot(
                                AssistantIntentOutcomeEnum.TRANSFER_AWAITING_AMOUNT, row.getExtractedAlias(), null));
                    }
                    if (AssistantIntentOutcomeEnum.TOPUP_AWAITING_AMOUNT.name().equals(row.getOutcomeCode())
                            && row.getExtractedAlias() != null) {
                        // For a top-up the alias slot carries the e-wallet provider code.
                        return Optional.of(new PendingTransferSlot(
                                AssistantIntentOutcomeEnum.TOPUP_AWAITING_AMOUNT, row.getExtractedAlias(), null));
                    }
                    if (AssistantIntentTypeEnum.TOPUP_BILL_INTENT.name().equals(row.getOutcomeCode())
                            && row.getExtractedAlias() != null) {
                        // A top-up draft was just shown: "jadi 70rb" re-drafts the same e-wallet.
                        return Optional.of(new PendingTransferSlot(
                                AssistantIntentOutcomeEnum.TOPUP_AWAITING_AMOUNT, row.getExtractedAlias(), null));
                    }
                    if (AssistantIntentOutcomeEnum.TRANSFER_AWAITING_RECIPIENT.name().equals(row.getOutcomeCode())) {
                        // No amount yet when the first name was unknown ("transfer cakra"): the next reply asks for it.
                        return Optional.of(new PendingTransferSlot(
                                AssistantIntentOutcomeEnum.TRANSFER_AWAITING_RECIPIENT, null,
                                row.getExtractedAmount() == null ? null : row.getExtractedAmount().longValue()));
                    }
                    return Optional.empty();
                });
    }

    /**
     * Most recent MUTATION_QUERY message in this session within the last 5 minutes, enabling short
     * multi-turn follow-ups like "kalau bulan lalu?" or "yang kopi aja?".
     */
    @Transactional(readOnly = true)
    public Optional<String> findRecentMutationMessage(String userId, String sessionId) {
        return findLatestMessageWithOutcome(userId, sessionId, AssistantIntentTypeEnum.MUTATION_QUERY.name());
    }

    /**
     * The message NARA just asked about because parser and model disagreed
     * ({@link AssistantIntentOutcomeEnum#ROUTING_CLARIFICATION}), within the last 5 minutes.
     */
    @Transactional(readOnly = true)
    public Optional<String> findPendingRoutingQuestion(String userId, String sessionId) {
        return findLatestMessageWithOutcome(userId, sessionId, AssistantIntentOutcomeEnum.ROUTING_CLARIFICATION.name());
    }

    private Optional<String> findLatestMessageWithOutcome(String userId, String sessionId, String outcomeCode) {
        if (isInvalidSessionContext(userId, sessionId)) {
            return Optional.empty();
        }
        return assistantIntentLogRepository.findLatestByUserIdAndSessionId(userId, sessionId)
                .filter(row -> row.isFreshFlag()
                        && outcomeCode.equals(row.getOutcomeCode())
                        && row.getMessageRedacted() != null
                        && !row.getMessageRedacted().isBlank())
                .map(LatestSessionIntentProjection::getMessageRedacted);
    }

    /**
     * Latest ACTIVE (not used, cancelled or expired) assistant transfer draft in this session.
     */
    @Transactional(readOnly = true)
    public Optional<ActiveDraft> findActiveDraft(String userId, String sessionId) {
        if (isInvalidSessionContext(userId, sessionId)) {
            return Optional.empty();
        }
        return transferDraftRepository.findLatestActiveSessionDraft(userId, sessionId)
                .map(assistantMapper::toActiveDraft);
    }

    /**
     * Cancels every still-active assistant transfer draft of this session except the ones created
     * by {@code keepIntentId}, so only the latest draft can be executed.
     */
    @Transactional
    public int cancelOtherSessionDrafts(String userId, String sessionId, String keepIntentId) {
        if (isInvalidSessionContext(userId, sessionId)) {
            return 0;
        }
        if (keepIntentId == null || keepIntentId.isBlank()) {
            return transferDraftRepository.cancelActiveSessionDrafts(userId, sessionId);
        }
        return transferDraftRepository.cancelOtherActiveSessionDrafts(userId, sessionId, keepIntentId);
    }

    /**
     * Cancels every still-active assistant draft of this session ("gak jadi", "batalin").
     */
    @Transactional
    public int cancelSessionDrafts(String userId, String sessionId) {
        if (isInvalidSessionContext(userId, sessionId)) {
            return 0;
        }
        return transferDraftRepository.cancelActiveSessionDrafts(userId, sessionId);
    }

    @Transactional(readOnly = true)
    public FollowUpSlots extractSlots(String userId, String message) {
        List<Account> activeAccounts = accountRepository
                .findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(userId, AccountStatusEnum.ACTIVE.name());
        return transferFollowUpParser.extractSlots(message, activeAccounts);
    }

    private Optional<PendingSuggestion> buildPendingSuggestionIfCandidatesPresent(LatestSessionIntentProjection row) {
        List<SuggestedRecipient> candidates = parseCandidates(row.getId(), row.getCandidatesJson());
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(assistantMapper.toPendingSuggestion(row, candidates));
    }

    private List<SuggestedRecipient> parseCandidates(String intentLogId, String candidatesJson) {
        if (candidatesJson == null || candidatesJson.isBlank()) {
            return List.of();
        }
        try {
            List<SuggestedRecipient> candidates = new ArrayList<>();
            for (JsonNode node : objectMapper.readTree(candidatesJson)) {
                String id = node.path(JSON_FIELD_ID).asString("");
                if (!id.isBlank()) {
                    candidates.add(new SuggestedRecipient(
                            id,
                            node.path(JSON_FIELD_ALIAS_NAME).asString(null),
                            node.path(JSON_FIELD_ACCOUNT_HOLDER_NAME).asString(null)
                    ));
                }
            }
            return candidates;
        } catch (Exception ex) {
            log.warn("Failed to parse suggested recipient candidates for intentLogId={}: {}",
                    intentLogId, ex.getMessage());
            return List.of();
        }
    }

    private static boolean isInvalidSessionContext(String userId, String sessionId) {
        return userId == null || sessionId == null || sessionId.isBlank();
    }
}
