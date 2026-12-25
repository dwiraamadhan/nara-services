package id.bni.nara.module.assistant.support;

import id.bni.nara.common.util.IdrFormatter;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantReplyMessageEnum;
import id.bni.nara.module.assistant.model.dto.internal.ActiveDraft;
import id.bni.nara.module.assistant.model.dto.internal.AssistantEdgeReply;
import id.bni.nara.module.assistant.model.dto.request.AssistantChatRequest;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.parser.ConversationEdgeCases;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedAction;
import id.bni.nara.module.assistant.service.TransferFollowUpService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Classifies conversational edge cases (cancel, complaint, future schedule, multi-amount, greeting,
 * acknowledgement) and builds deterministic replies before invoking NLU or downstream execution.
 */
@Component
@RequiredArgsConstructor
public class AssistantEdgeCaseHandler {

    private final ConversationEdgeCases conversationEdgeCases;
    private final TransferFollowUpService transferFollowUpService;
    private final Tier0IndonesianParser tier0Parser;

    public Optional<AssistantEdgeReply> tryHandle(String userId, AssistantChatRequest req, String message) {
        if (req.selectedOptionId() != null && !req.selectedOptionId().isBlank()) {
            return Optional.empty();
        }
        ConversationEdgeCases.Kind kind = conversationEdgeCases.classify(message);
        return switch (kind) {
            case NONE -> Optional.empty();
            case CANCEL -> Optional.of(handleCancel(userId, req.sessionId()));
            case COMPLAINT -> Optional.of(generalHelpReply(
                    ParsedAction.UNKNOWN, AssistantReplyMessageEnum.COMPLAINT_ACKNOWLEDGEMENT));
            case DOUBLE_CHARGE -> fixed(AssistantReplyMessageEnum.DOUBLE_CHARGE_HELP);
            case UNRECOGNIZED_TRANSACTION -> fixed(AssistantReplyMessageEnum.UNRECOGNIZED_TRANSACTION_HELP);
            case FUTURE_SCHEDULE -> Optional.of(generalHelpReply(
                    ParsedAction.RECURRING, AssistantReplyMessageEnum.FUTURE_SCHEDULE_UNAVAILABLE));
            case MULTI_AMOUNT -> Optional.of(new AssistantEdgeReply(
                    tier0Parser.detectAction(tier0Parser.normalizeTypos(message)),
                    new AssistantChatResponse(null, AssistantIntentTypeEnum.CLARIFICATION.name(),
                            AssistantReplyMessageEnum.MULTI_AMOUNT_CLARIFICATION.getTemplate(), null)));
            case NON_MONEY_OBJECT -> Optional.of(generalHelpReply(ParsedAction.UNKNOWN,
                    AssistantReplyMessageEnum.TRANSFER_NON_MONEY_OBJECT.format(
                            conversationEdgeCases.nonMoneyObject(message).orElse("itu"))));
            case PIN_SHARED -> fixed(AssistantReplyMessageEnum.PIN_SHARED_IN_CHAT);
            case PIN_HELP -> fixed(AssistantReplyMessageEnum.PIN_HELP_UNAVAILABLE);
            case RISKY_FINANCE -> fixed(AssistantReplyMessageEnum.RISKY_FINANCE_REFUSED);
            case GAME_TOPUP -> fixed(AssistantReplyMessageEnum.GAME_TOPUP_UNAVAILABLE);
            case MONEY_REQUEST -> fixed(AssistantReplyMessageEnum.MONEY_REQUEST_UNAVAILABLE);
            case NEGATIVE_AMOUNT -> fixed(AssistantReplyMessageEnum.NEGATIVE_AMOUNT);
            case UNSAVED_ACCOUNT_NUMBER -> fixed(AssistantReplyMessageEnum.UNSAVED_ACCOUNT_NUMBER);
            case OWN_ACCOUNT_TRANSFER -> fixed(AssistantReplyMessageEnum.OWN_ACCOUNT_TRANSFER_UNAVAILABLE);
            case FUTURE_PERIOD -> fixed(AssistantReplyMessageEnum.MUTATION_FUTURE_PERIOD);
            case GREETING -> Optional.of(generalHelpReply(
                    ParsedAction.UNKNOWN, AssistantReplyMessageEnum.GREETING_WELCOME));
            case CONVERSATIONAL_REPAIR -> handleConversationalRepair(userId, req.sessionId());
            case ACKNOWLEDGEMENT -> handleAcknowledgement(userId, req.sessionId(), req.message());
        };
    }

    private AssistantEdgeReply handleCancel(String userId, String sessionId) {
        Optional<ActiveDraft> active = transferFollowUpService.findActiveDraft(userId, sessionId);
        int cancelled = transferFollowUpService.cancelSessionDrafts(userId, sessionId);

        String reply = active
                .map(this::formatCancelledDraftReply)
                .orElseGet(() -> cancelled > 0
                        ? AssistantReplyMessageEnum.CANCEL_PREVIOUS_DRAFT.getTemplate()
                        : AssistantReplyMessageEnum.CANCEL_NO_ACTIVE_DRAFT.getTemplate());

        return generalHelpReply(ParsedAction.TRANSFER, reply);
    }

    private String formatCancelledDraftReply(ActiveDraft draft) {
        return draft.amount() != null
                ? AssistantReplyMessageEnum.CANCEL_DRAFT_WITH_AMOUNT.format(
                        draft.holderName(), IdrFormatter.formatIdr(draft.amount()))
                : AssistantReplyMessageEnum.CANCEL_DRAFT_WITHOUT_AMOUNT.format(draft.holderName());
    }

    private static final Pattern THANKS = Pattern.compile("(?i)\\b(?:makasi\\w*|terima\\s*kasih|trims|tq|thanks?|thx)\\b");

    private Optional<AssistantEdgeReply> handleConversationalRepair(String userId, String sessionId) {
        if (transferFollowUpService.findPendingSuggestion(userId, sessionId).isPresent()) {
            return Optional.empty();
        }
        return Optional.of(new AssistantEdgeReply(
                ParsedAction.UNKNOWN,
                new AssistantChatResponse(
                        null,
                        AssistantIntentTypeEnum.CLARIFICATION.name(),
                        AssistantReplyMessageEnum.CONVERSATIONAL_REPAIR_REPLY.getTemplate(),
                        null
                )
        ));
    }

    private Optional<AssistantEdgeReply> handleAcknowledgement(String userId, String sessionId, String message) {
        if (transferFollowUpService.findPendingSuggestion(userId, sessionId).isPresent()) {
            return Optional.empty();
        }
        String reply = transferFollowUpService.findActiveDraft(userId, sessionId)
                .map(draft -> AssistantReplyMessageEnum.ACKNOWLEDGEMENT_PENDING_DRAFT.format(draft.holderName()))
                .orElseGet(() -> THANKS.matcher(message).find()
                        ? AssistantReplyMessageEnum.ACKNOWLEDGEMENT_IDLE.getTemplate()
                        : AssistantReplyMessageEnum.ACKNOWLEDGEMENT_IDLE_NO_THANKS.getTemplate());
        return Optional.of(generalHelpReply(ParsedAction.UNKNOWN, reply));
    }

    private Optional<AssistantEdgeReply> fixed(AssistantReplyMessageEnum messageEnum) {
        return Optional.of(generalHelpReply(ParsedAction.UNKNOWN, messageEnum));
    }

    private AssistantEdgeReply generalHelpReply(ParsedAction action, AssistantReplyMessageEnum messageEnum) {
        return generalHelpReply(action, messageEnum.getTemplate());
    }

    private AssistantEdgeReply generalHelpReply(ParsedAction action, String replyText) {
        return new AssistantEdgeReply(
                action,
                new AssistantChatResponse(null, AssistantIntentTypeEnum.GENERAL_HELP.name(), replyText, null)
        );
    }
}
