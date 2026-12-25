package id.bni.nara.unit;

import id.bni.nara.common.config.AiProviderProperties;
import id.bni.nara.module.assistant.ai.NluRoutingMode;
import id.bni.nara.module.assistant.ai.NluRoutingPolicy;
import id.bni.nara.module.assistant.ai.NluRoutingPolicy.Outcome;
import id.bni.nara.module.assistant.ai.OnnxLocalNluProvider;
import id.bni.nara.module.assistant.ai.OnnxLocalNluProvider.InferenceDetail;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedAction;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.Tier0Result;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class NluRoutingPolicyTest {

    private static Tier0Result t0(ParsedAction a, Long amount, String recipient, String provider) {
        return new Tier0Result(a, amount, recipient, provider, null, null);
    }

    private static InferenceDetail accepted(String label, double p1) {
        return new InferenceDetail(label, label, p1, 1 - p1, 2 * p1 - 1, "ACCEPTED");
    }

    private static InferenceDetail oos(double p1) {
        return new InferenceDetail("OUT_OF_SCOPE", "OUT_OF_SCOPE", p1, 1 - p1, 2 * p1 - 1, "OOS_CLASS_PREDICTED");
    }

    private static InferenceDetail gated(String rawLabel, String reason) {
        return new InferenceDetail(rawLabel, "OUT_OF_SCOPE", 0.6, 0.3, 0.3, reason);
    }

    @Test
    void agreementAndMissingModelKeepTier0() {
        var weakMutation = t0(ParsedAction.MUTATION_QUERY, null, null, null);
        assertThat(NluRoutingPolicy.decide(weakMutation, accepted("MUTATION_QUERY", 0.99)).outcome()).isEqualTo(Outcome.KEEP_TIER0);
        assertThat(NluRoutingPolicy.decide(weakMutation, null).outcome()).isEqualTo(Outcome.KEEP_TIER0);
        assertThat(NluRoutingPolicy.decide(t0(ParsedAction.UNKNOWN, null, null, null), accepted("TRANSFER", 0.99)).outcome())
                .isEqualTo(Outcome.KEEP_TIER0);
    }

    @Test
    void lowConfidenceModelAbstains() {
        var weak = t0(ParsedAction.QUEST_PROGRESS, null, null, null);
        assertThat(NluRoutingPolicy.decide(weak, gated("TRANSFER", "LOW_CONFIDENCE")).outcome()).isEqualTo(Outcome.KEEP_TIER0);
        assertThat(NluRoutingPolicy.decide(weak, gated("TRANSFER", "LOW_MARGIN")).outcome()).isEqualTo(Outcome.KEEP_TIER0);
        assertThat(NluRoutingPolicy.decide(weak, gated("TRANSFER", "INFERENCE_ERROR")).outcome()).isEqualTo(Outcome.KEEP_TIER0);
        // An OOS guess below the trust bar is not enough to reject a Tier-0 hit.
        assertThat(NluRoutingPolicy.decide(weak, oos(0.62)).outcome()).isEqualTo(Outcome.KEEP_TIER0);
    }

    @Test
    void confidentModelOverridesWeakTier0() {
        // "mau kasih hadiah nikah ke lutfi 300k": regex says QUEST because of "hadiah".
        var quest = t0(ParsedAction.QUEST_PROGRESS, 300_000L, null, null);
        var d = NluRoutingPolicy.decide(quest, accepted("TRANSFER", 0.97));
        assertThat(d.outcome()).isEqualTo(Outcome.OVERRIDE_ACTION);
        assertThat(d.action()).isEqualTo(ParsedAction.TRANSFER);

        // A top-up without a named e-wallet is a weak signal too.
        var topup = t0(ParsedAction.TOPUP_EWALLET, 400_000L, null, null);
        assertThat(NluRoutingPolicy.decide(topup, accepted("TRANSFER", 0.95)).action()).isEqualTo(ParsedAction.TRANSFER);
    }

    @Test
    void confidentOutOfScopeRejectsWeakTier0() {
        var mutation = t0(ParsedAction.MUTATION_QUERY, null, null, null);
        var d = NluRoutingPolicy.decide(mutation, oos(0.97));
        assertThat(d.outcome()).isEqualTo(Outcome.REJECT_OUT_OF_SCOPE);

        // Transfer verb but no amount/recipient is still weak: "kirim otp orang lain ke nomor whatsapp saya".
        var halfCommand = t0(ParsedAction.TRANSFER, null, "nomor whatsapp saya", null);
        assertThat(NluRoutingPolicy.decide(halfCommand, oos(0.97)).outcome()).isEqualTo(Outcome.REJECT_OUT_OF_SCOPE);
    }

    @Test
    void confidentOutOfScopeRejectsAQuestKeywordInAnOffTopicQuestion() {
        // "voucher hotel di bali murah": the keyword alone is not a Quest question.
        var quest = t0(ParsedAction.QUEST_PROGRESS, null, null, null);
        assertThat(NluRoutingPolicy.decide(quest, oos(0.99)).outcome()).isEqualTo(Outcome.REJECT_OUT_OF_SCOPE);
    }

    @Test
    void onlyAReadingThatCanMoveMoneyNeedsTheUsersChoice() {
        var mutation = t0(ParsedAction.MUTATION_QUERY, null, null, null);
        var topup = t0(ParsedAction.TOPUP_EWALLET, null, null, null);
        assertThat(needsChoice(mutation, "SPENDING_ANOMALY")).isFalse();
        assertThat(needsChoice(mutation, "QUEST_PROGRESS")).isFalse();
        assertThat(needsChoice(mutation, "TOPUP_EWALLET")).isTrue();
        assertThat(needsChoice(topup, "MUTATION_QUERY")).isTrue();
        assertThat(needsChoice(topup, "TRANSFER")).isTrue();
        assertThat(needsChoice(mutation, "MUTATION_QUERY")).as("agreement").isFalse();
    }

    private static boolean needsChoice(Tier0Result tier0, String modelLabel) {
        return NluRoutingPolicy.needsUserChoice(tier0.action(), NluRoutingPolicy.decide(tier0, accepted(modelLabel, 0.98)));
    }

    @Test
    void outOfScopeNeverRejectsATransferToAOneWordName() {
        // "kirim ke yoga": model 2.1 says OOS; the contact lookup answers "not found" instead, without a draft.
        var named = t0(ParsedAction.TRANSFER, null, "yoga", null);
        assertThat(NluRoutingPolicy.decide(named, oos(0.99)).outcome()).isEqualTo(Outcome.KEEP_TIER0);
    }

    @Test
    void outOfScopeNeverRejectsAQuestionAboutPastTransfers() {
        var history = new Tier0IndonesianParser().parse("kapan terakhir aku transfer ke dewi");
        assertThat(NluRoutingPolicy.decide(history, oos(0.99)).outcome()).isEqualTo(Outcome.KEEP_TIER0);
    }

    @Test
    void completeTier0CommandsAreNeverOverruled() {
        var transfer = t0(ParsedAction.TRANSFER, 200_000L, "siti", null);
        assertThat(NluRoutingPolicy.decide(transfer, oos(0.99)).outcome()).isEqualTo(Outcome.KEEP_TIER0);
        assertThat(NluRoutingPolicy.decide(transfer, accepted("TOPUP_EWALLET", 0.99)).outcome()).isEqualTo(Outcome.KEEP_TIER0);

        var topup = t0(ParsedAction.TOPUP_EWALLET, 50_000L, null, "GOPAY");
        assertThat(NluRoutingPolicy.decide(topup, accepted("TRANSFER", 0.99)).outcome()).isEqualTo(Outcome.KEEP_TIER0);
    }

    @Test
    void splitBillAndRecurringAreOnlyRejectedNeverReplaced() {
        var split = t0(ParsedAction.SPLIT_BILL, null, null, null);
        assertThat(NluRoutingPolicy.decide(split, accepted("TRANSFER", 0.99)).outcome()).isEqualTo(Outcome.KEEP_TIER0);
        assertThat(NluRoutingPolicy.decide(split, oos(0.98)).outcome()).isEqualTo(Outcome.REJECT_OUT_OF_SCOPE);

        var recurring = t0(ParsedAction.RECURRING, null, null, null);
        assertThat(NluRoutingPolicy.decide(recurring, oos(0.98)).outcome()).isEqualTo(Outcome.REJECT_OUT_OF_SCOPE);
    }

    @Test
    void routingModeParsingDefaultsToShadow() {
        assertThat(NluRoutingMode.parse("enforce")).isEqualTo(NluRoutingMode.ENFORCE);
        assertThat(NluRoutingMode.parse(" ENFORCE ")).isEqualTo(NluRoutingMode.ENFORCE);
        assertThat(NluRoutingMode.parse("ask")).isEqualTo(NluRoutingMode.ASK);
        assertThat(NluRoutingMode.parse("off")).isEqualTo(NluRoutingMode.OFF);
        assertThat(NluRoutingMode.parse("shadow")).isEqualTo(NluRoutingMode.SHADOW);
        assertThat(NluRoutingMode.parse(null)).isEqualTo(NluRoutingMode.SHADOW);
        assertThat(NluRoutingMode.parse("typo")).isEqualTo(NluRoutingMode.SHADOW);
        assertThat(AiProviderProperties.OnnxProperties.defaults().routingMode()).isEqualTo("shadow");
        assertThat(new AiProviderProperties.OnnxProperties("x", 0.78, 0.25, 64).routingMode()).isEqualTo("shadow");
    }

    /** Needs the real model (gitignored; see scripts/fetch-model.sh). Skipped when it is not installed. */
    @Test
    void withRealModelRegexMistakesAreCorrectedAndOffTopicIsRejected() {
        var parser = new Tier0IndonesianParser();
        try (OnnxLocalNluProvider provider = new OnnxLocalNluProvider(
                new AiProviderProperties("onnx-local", "", "", "", 5000, null,
                        new AiProviderProperties.OnnxProperties("./models/nara-intent-onnx", 0.78, 0.25, 64, "enforce"), false),
                parser, new ObjectMapper())) {
            assumeTrue(provider.isEnabled(), "ONNX model not installed");

            // Regex reads "hadiah" as Quest; the sentence is a transfer.
            String gift = "mau kasih hadiah nikah ke lutfi 300k";
            assertThat(parser.parse(gift).action()).isEqualTo(ParsedAction.QUEST_PROGRESS);
            var d1 = NluRoutingPolicy.decide(parser.parse(gift), provider.analyze(gift).detail());
            assertThat(d1.action()).isEqualTo(ParsedAction.TRANSFER);

            // Casual Quest questions must survive now that OOS may reject a Quest keyword (model 2.0 failed this).
            for (String q : new String[]{"klaim hadiah tantangan hemat gimana caranya", "lencana baru apa yang kebuka",
                    "voucher ku masih ada berapa", "progres aku sampai mana", "tukar voucher dimana"}) {
                assertThat(NluRoutingPolicy.decide(parser.parse(q), provider.analyze(q).detail()).outcome())
                        .as(q).isEqualTo(Outcome.KEEP_TIER0);
            }

            // Complete commands stay as the regex read them.
            String cmd = "transfer ke siti 200rb";
            assertThat(NluRoutingPolicy.decide(parser.parse(cmd), provider.analyze(cmd).detail()).changesRouting()).isFalse();
        }
    }
}
