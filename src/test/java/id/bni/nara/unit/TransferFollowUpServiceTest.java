package id.bni.nara.unit;

import id.bni.nara.module.accounts.mapper.AccountMapper;
import id.bni.nara.module.accounts.model.constants.AccountStatusEnum;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.assistant.mapper.AssistantMapper;
import id.bni.nara.module.assistant.model.constants.AssistantIntentOutcomeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.constants.ConfirmationReplyEnum;
import id.bni.nara.module.assistant.model.dto.internal.ActiveDraft;
import id.bni.nara.module.assistant.model.dto.internal.PendingSuggestion;
import id.bni.nara.module.assistant.model.dto.internal.PendingTransferSlot;
import id.bni.nara.module.assistant.model.dto.internal.SuggestedRecipient;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.parser.TransferFollowUpParser;
import id.bni.nara.module.assistant.repository.AssistantIntentLogRepository;
import id.bni.nara.module.assistant.repository.projection.LatestSessionIntentProjection;
import id.bni.nara.module.assistant.service.TransferFollowUpService;
import id.bni.nara.module.transfers.repository.TransferDraftRepository;
import id.bni.nara.module.transfers.repository.projection.ActiveSessionDraftProjection;
import org.junit.jupiter.api.Test;
import org.springframework.data.projection.SpelAwareProxyProjectionFactory;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TransferFollowUpServiceTest {

    private final AssistantIntentLogRepository assistantIntentLogRepository = mock(AssistantIntentLogRepository.class);
    private final TransferDraftRepository transferDraftRepository = mock(TransferDraftRepository.class);
    private final AccountRepository accountRepository = mock(AccountRepository.class);
    private final TransferFollowUpParser parser = new TransferFollowUpParser(new Tier0IndonesianParser());
    private final AssistantMapper assistantMapper = new AssistantMapper(new AccountMapper());
    private final TransferFollowUpService service = new TransferFollowUpService(
            assistantIntentLogRepository,
            transferDraftRepository,
            accountRepository,
            parser,
            assistantMapper,
            new ObjectMapper()
    );

    private static Account account(String id, String number, String productName) {
        Account a = new Account();
        a.setId(id);
        a.setAccountNumber(number);
        a.setProductName(productName);
        a.setStatus(AccountStatusEnum.ACTIVE.name());
        return a;
    }

    // Mirrors the demo seed: TAPLUS BNI (primary), TAPLUS BISNIS, TAPLUS.
    private final List<Account> accounts = List.of(
            account("acc_01", "1000000001", "TAPLUS BNI"),
            account("acc_02", "1000000002", "TAPLUS BISNIS"),
            account("acc_03", "1000000003", "TAPLUS")
    );

    @Test
    void amountOnlyFollowUp() {
        var slots = parser.extractSlots("jadinya 500k aja deh", accounts);
        assertThat(slots.amount()).isEqualTo(500_000L);
        assertThat(slots.recipientQuery()).isNull();
        assertThat(slots.sourceAccount()).isNull();
        assertThat(slots.isEmpty()).isFalse();

        assertThat(parser.extractSlots("eh setengah juta aja", accounts).amount()).isEqualTo(500_000L);
    }

    @Test
    void recipientOnlyFollowUp() {
        var slots = parser.extractSlots("eh ke budi aja", accounts);
        assertThat(slots.recipientQuery()).isEqualTo("budi");
        assertThat(slots.amount()).isNull();
        assertThat(slots.sourceAccount()).isNull();
    }

    @Test
    void sourceAccountFollowUpByNameOrDigits() {
        var byName = parser.extractSlots("pakai rekening bisnis aja", accounts);
        assertThat(byName.sourceAccount().getId()).isEqualTo("acc_02");
        assertThat(byName.recipientQuery()).isNull();
        assertThat(byName.amount()).isNull();

        // "ganti ke rekening ..." must not be mistaken for a recipient called "rekening bisnis".
        var switchTo = parser.extractSlots("ganti ke rekening bisnis", accounts);
        assertThat(switchTo.sourceAccount().getId()).isEqualTo("acc_02");
        assertThat(switchTo.recipientQuery()).isNull();

        // Account digits are not an amount.
        var byDigits = parser.extractSlots("pakai rekening 0002", accounts);
        assertThat(byDigits.sourceAccount().getId()).isEqualTo("acc_02");
        assertThat(byDigits.amount()).isNull();

        // Plain "taplus" prefers the exact TAPLUS account over TAPLUS BNI / TAPLUS BISNIS.
        assertThat(parser.extractSlots("pake taplus", accounts).sourceAccount().getId()).isEqualTo("acc_03");
    }

    @Test
    void combinedFollowUp() {
        var slots = parser.extractSlots("ke siti 300rb pakai rekening bisnis", accounts);
        assertThat(slots.amount()).isEqualTo(300_000L);
        assertThat(slots.recipientQuery()).isEqualTo("siti");
        assertThat(slots.sourceAccount().getId()).isEqualTo("acc_02");
    }

    @Test
    void unrelatedOrAmbiguousMessagesYieldNoSlots() {
        assertThat(parser.extractSlots("makasih ya", accounts).isEmpty()).isTrue();
        // Unknown account names are ignored rather than guessed.
        assertThat(parser.extractSlots("pakai rekening mandiri", accounts).sourceAccount()).isNull();
    }

    @Test
    void bareAmountRevisionDetection() {
        assertThat(parser.isBareAmountRevision("300k aja")).isTrue();
        assertThat(parser.isBareAmountRevision("jadinya 500k aja deh")).isTrue();
        assertThat(parser.isBareAmountRevision("eh ganti jadi setengah juta")).isTrue();
        assertThat(parser.isBareAmountRevision("Rp 250.000 aja ya")).isTrue();
        // Extra content means the NLU model should get a say.
        assertThat(parser.isBareAmountRevision("kenapa saldo 500k ku hilang")).isFalse();
        assertThat(parser.isBareAmountRevision("isi gopay 300k aja")).isFalse();
        assertThat(parser.isBareAmountRevision("makasih ya")).isFalse();
    }

    @Test
    void classifiesConfirmationReplies() {
        for (String yes : List.of("iya", "Iya betul", "ya", "yaa itu", "betul", "ok lanjut", "oke", "sip")) {
            assertThat(parser.classifyReply(yes)).as(yes).isEqualTo(ConfirmationReplyEnum.YES);
        }
        for (String no : List.of("bukan", "Bukan itu", "salah", "gak", "nggak jadi", "batal")) {
            assertThat(parser.classifyReply(no)).as(no).isEqualTo(ConfirmationReplyEnum.NO);
        }
        assertThat(parser.classifyReply("rina kartika")).isEqualTo(ConfirmationReplyEnum.NONE);
        assertThat(parser.classifyReply("yang wijaya")).isEqualTo(ConfirmationReplyEnum.NONE);
    }

    @Test
    void picksSuggestedCandidateByName() {
        var wijaya = new SuggestedRecipient("rcp_01", "ANDI WIJAYA", "ANDI WIJAYA");
        var pratama = new SuggestedRecipient("rcp_06", "ANDI PRATAMA", "ANDI PRATAMA");
        var both = List.of(wijaya, pratama);
        assertThat(parser.pickCandidateByName("yang wijaya", both)).contains(wijaya);
        assertThat(parser.pickCandidateByName("andi pratama", both)).contains(pratama);
        assertThat(parser.pickCandidateByName("andi", both)).isEmpty();
        assertThat(parser.pickCandidateByName("iya", both)).isEmpty();
    }

    @Test
    void cancelsSessionDraftsViaRepositoryMethods() {
        when(transferDraftRepository.cancelActiveSessionDrafts("usr_01", "ses_01")).thenReturn(1);
        when(transferDraftRepository.cancelOtherActiveSessionDrafts("usr_01", "ses_01", "intent_2")).thenReturn(2);

        assertThat(service.cancelSessionDrafts("usr_01", "ses_01")).isEqualTo(1);
        assertThat(service.cancelOtherSessionDrafts("usr_01", "ses_01", "intent_2")).isEqualTo(2);

        verify(transferDraftRepository).cancelActiveSessionDrafts("usr_01", "ses_01");
        verify(transferDraftRepository).cancelOtherActiveSessionDrafts("usr_01", "ses_01", "intent_2");
    }

    @Test
    void findActiveDraft_mapsProjectionViaAssistantMapper() {
        ActiveSessionDraftProjection projection = mock(ActiveSessionDraftProjection.class);
        when(projection.getId()).thenReturn("drf_01");
        when(projection.getIntentId()).thenReturn("intent_01");
        when(projection.getRecipientId()).thenReturn("rcp_01");
        when(projection.getSourceAccountId()).thenReturn("acc_01");
        when(projection.getAmount()).thenReturn(BigDecimal.valueOf(350_000L));
        when(projection.getDestAccountHolderName()).thenReturn("Siti Rahmawati");
        when(transferDraftRepository.findLatestActiveSessionDraft("usr_01", "ses_01"))
                .thenReturn(Optional.of(projection));

        Optional<ActiveDraft> result = service.findActiveDraft("usr_01", "ses_01");

        assertThat(result).contains(new ActiveDraft(
                "drf_01", "intent_01", "rcp_01", "acc_01", 350_000L, "Siti Rahmawati"
        ));
    }

    @Test
    void findPendingSuggestion_parsesValidCandidatesAndHandlesCorruptJsonGracefully() {
        LatestSessionIntentProjection validRow = mock(LatestSessionIntentProjection.class);
        when(validRow.getId()).thenReturn("intent_sug");
        when(validRow.getOutcomeCode()).thenReturn(AssistantIntentOutcomeEnum.RECIPIENT_SUGGESTION.name());
        when(validRow.isFreshFlag()).thenReturn(true);
        when(validRow.getExtractedAlias()).thenReturn("Rina");
        when(validRow.getExtractedAmount()).thenReturn(BigDecimal.valueOf(150_000L));
        when(validRow.getCandidatesJson())
                .thenReturn("[{\"id\":\"rcp_01\",\"aliasName\":\"Rina\",\"accountHolderName\":\"Rina Kartika\"}]");
        when(assistantIntentLogRepository.findLatestByUserIdAndSessionId("usr_01", "ses_01"))
                .thenReturn(Optional.of(validRow));

        Optional<PendingSuggestion> validResult = service.findPendingSuggestion("usr_01", "ses_01");
        assertThat(validResult).isPresent();
        assertThat(validResult.get().candidates()).containsExactly(
                new SuggestedRecipient("rcp_01", "Rina", "Rina Kartika")
        );

        LatestSessionIntentProjection corruptRow = mock(LatestSessionIntentProjection.class);
        when(corruptRow.getId()).thenReturn("intent_bad");
        when(corruptRow.getOutcomeCode()).thenReturn(AssistantIntentOutcomeEnum.RECIPIENT_SUGGESTION.name());
        when(corruptRow.isFreshFlag()).thenReturn(true);
        when(corruptRow.getCandidatesJson()).thenReturn("{not-valid-json");
        when(assistantIntentLogRepository.findLatestByUserIdAndSessionId("usr_01", "ses_bad"))
                .thenReturn(Optional.of(corruptRow));

        assertThat(service.findPendingSuggestion("usr_01", "ses_bad")).isEmpty();
    }

    @Test
    void findPendingTransferSlot_unknownNameWithoutAmountAndFreshTopupDraftAreBothResumable() {
        LatestSessionIntentProjection notFound = mock(LatestSessionIntentProjection.class);
        when(notFound.getOutcomeCode()).thenReturn(AssistantIntentOutcomeEnum.TRANSFER_AWAITING_RECIPIENT.name());
        when(notFound.isFreshFlag()).thenReturn(true);
        when(assistantIntentLogRepository.findLatestByUserIdAndSessionId("usr_01", "ses_nf")).thenReturn(Optional.of(notFound));
        assertThat(service.findPendingTransferSlot("usr_01", "ses_nf")).contains(
                new PendingTransferSlot(AssistantIntentOutcomeEnum.TRANSFER_AWAITING_RECIPIENT, null, null));

        LatestSessionIntentProjection topupDraft = mock(LatestSessionIntentProjection.class);
        when(topupDraft.getOutcomeCode()).thenReturn(AssistantIntentTypeEnum.TOPUP_BILL_INTENT.name());
        when(topupDraft.getExtractedAlias()).thenReturn("GOPAY");
        when(topupDraft.isFreshFlag()).thenReturn(true);
        when(assistantIntentLogRepository.findLatestByUserIdAndSessionId("usr_01", "ses_tu")).thenReturn(Optional.of(topupDraft));
        assertThat(service.findPendingTransferSlot("usr_01", "ses_tu")).contains(
                new PendingTransferSlot(AssistantIntentOutcomeEnum.TOPUP_AWAITING_AMOUNT, "GOPAY", null));
    }

    @Test
    void extractSlots_queriesActiveAccountsFromDatabaseAndDelegatesToParser() {
        when(accountRepository.findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                "usr_01", AccountStatusEnum.ACTIVE.name()
        )).thenReturn(accounts);

        var slots = service.extractSlots("usr_01", "pakai rekening bisnis 250rb");

        assertThat(slots.amount()).isEqualTo(250_000L);
        assertThat(slots.sourceAccount()).isNotNull();
        assertThat(slots.sourceAccount().getId()).isEqualTo("acc_02");
        verify(accountRepository).findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                "usr_01", AccountStatusEnum.ACTIVE.name()
        );
    }

    /** Real Spring Data projection, not a mock: a default method on the interface would hide the column's value. */
    @Test
    void earlierMessageIsReadFromTheProjectionForRoutingQuestionsAndMutations() {
        var rows = new SpelAwareProxyProjectionFactory();
        when(assistantIntentLogRepository.findLatestByUserIdAndSessionId("usr_01", "ses_ask")).thenReturn(Optional.of(
                rows.createProjection(LatestSessionIntentProjection.class, Map.of("outcomeCode", "ROUTING_CLARIFICATION",
                        "messageRedacted", "riwayat transfer minggu lalu", "fresh", 1))));
        when(assistantIntentLogRepository.findLatestByUserIdAndSessionId("usr_01", "ses_mut")).thenReturn(Optional.of(
                rows.createProjection(LatestSessionIntentProjection.class, Map.of("outcomeCode", "MUTATION_QUERY",
                        "messageRedacted", "jajan kopi bulan ini", "fresh", 1))));

        assertThat(service.findPendingRoutingQuestion("usr_01", "ses_ask")).contains("riwayat transfer minggu lalu");
        assertThat(service.findRecentMutationMessage("usr_01", "ses_mut")).contains("jajan kopi bulan ini");
        assertThat(service.findPendingRoutingQuestion("usr_01", "ses_mut")).isEmpty();
    }
}
