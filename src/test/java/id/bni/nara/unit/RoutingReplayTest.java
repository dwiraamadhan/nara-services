package id.bni.nara.unit;

import id.bni.nara.common.config.AiProviderProperties;
import id.bni.nara.module.assistant.ai.NluRoutingPolicy;
import id.bni.nara.module.assistant.ai.NluRoutingPolicy.Outcome;
import id.bni.nara.module.assistant.ai.OnnxLocalNluProvider;
import id.bni.nara.module.assistant.ai.OnnxLocalNluProvider.Analysis;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedAction;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.Tier0Result;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Replays labelled sentences through the real Tier-0 parser, the real ONNX model, and
 * {@link NluRoutingPolicy}, comparing the routing modes. Skipped when the model or the validation
 * split (nlp-training/data/val.jsonl, created by prepare_dataset.py) is missing. The report is written to
 * target/routing-replay.txt and summarised in docs/NLU_ASSISTANT.md.
 */
class RoutingReplayTest {

    private record Row(String text, String label, String subgroup) {
    }

    /** What the app would do with the message in each mode: the final action, OOS, or UNKNOWN (help text). */
    private enum Final { TRANSFER, TOPUP_EWALLET, MUTATION_QUERY, SPENDING_ANOMALY, QUEST_PROGRESS, SPLIT_BILL, RECURRING, OUT_OF_SCOPE, UNKNOWN }

    private static Final of(ParsedAction a) {
        return Final.valueOf(a.name());
    }

    @Test
    void enforceModeIsAtLeastAsAccurateAsTier0OnlyOnHeldOutSentences() throws Exception {
        replay(Path.of("nlp-training/data/val.jsonl"), Path.of("target/routing-replay.txt"), "", true);
    }

    /** Hand-written sentences whose misses are never copied into the training data: a report, not a gate. */
    @Test
    void reportsRoutingModesOnTheBlindHoldout() throws Exception {
        Path blind = Path.of("nlp-training/eval/holdout_blind.jsonl");
        replay(blind, Path.of("target/routing-replay-blind.txt"), "blind_ai", false);
        replay(blind, Path.of("target/routing-replay-blind-tim.txt"), "blind_tim", false);
        replay(blind, Path.of("target/routing-replay-blind-persona.txt"), "persona_", false);
    }

    private static void replay(Path valPath, Path reportPath, String subgroupPrefix, boolean gate) throws Exception {
        assumeTrue(Files.isRegularFile(valPath), "run `uv run prepare_dataset.py` in nlp-training first");

        ObjectMapper mapper = new ObjectMapper();
        Tier0IndonesianParser parser = new Tier0IndonesianParser();
        List<Row> rows = new ArrayList<>();
        for (String line : Files.readAllLines(valPath)) {
            if (!line.isBlank()) {
                JsonNode n = mapper.readTree(line);
                Row row = new Row(n.path("text").asString(), n.path("label").asString(), n.path("subgroup").asString(""));
                if (row.subgroup().startsWith(subgroupPrefix)) {
                    rows.add(row);
                }
            }
        }

        try (OnnxLocalNluProvider provider = new OnnxLocalNluProvider(
                new AiProviderProperties("onnx-local", "", "", "", 5000, null,
                        new AiProviderProperties.OnnxProperties("./models/nara-intent-onnx", 0.60, 0.20, 64, "enforce"), false),
                parser, mapper)) {
            assumeTrue(provider.isEnabled(), "ONNX model not installed (scripts/fetch-model.sh)");

            int inDomain = 0;
            int oos = 0;
            int regexOnlyCorrect = 0;
            int offCorrect = 0;
            int enforceCorrect = 0;
            int regexOnlyLeak = 0;
            int offLeak = 0;
            int enforceLeak = 0;
            int askedNeeded = 0;
            int askedNeedlessly = 0;
            int askedOos = 0;
            int askCorrect = 0;
            int askLeak = 0;
            StringBuilder report = new StringBuilder();

            for (Row r : rows) {
                Tier0Result t0 = parser.parse(r.text());
                Analysis analysis = provider.analyze(r.text());

                // Regex only (model disabled): what Tier-0 says, UNKNOWN when it has no opinion.
                Final regexOnly = of(t0.action());

                // OFF (today's behaviour): the model is only consulted when Tier-0 is UNKNOWN.
                Final off = t0.action() != ParsedAction.UNKNOWN ? of(t0.action()) : modelFinal(analysis);

                // ENFORCE: policy over Tier-0 hits, model fallback for UNKNOWN.
                Final enforce;
                if (t0.action() == ParsedAction.UNKNOWN) {
                    enforce = modelFinal(analysis);
                } else {
                    var decision = NluRoutingPolicy.decide(t0, analysis.detail());
                    enforce = decision.outcome() == Outcome.REJECT_OUT_OF_SCOPE ? Final.OUT_OF_SCOPE
                            : decision.outcome() == Outcome.OVERRIDE_ACTION ? of(decision.action())
                            : of(t0.action());
                }

                // ASK: the user is asked when the model reads another intent that can move money; between two
                // read-only intents the model is followed. A rejected Tier-0 hit is dropped, so the model
                // answers as it does for UNKNOWN.
                var askDecision = NluRoutingPolicy.decide(t0, analysis.detail());
                boolean asks = NluRoutingPolicy.needsUserChoice(t0.action(), askDecision);
                Final ask = askDecision.outcome() == Outcome.REJECT_OUT_OF_SCOPE ? modelFinal(analysis)
                        : askDecision.outcome() == Outcome.OVERRIDE_ACTION ? of(askDecision.action()) : off;
                if (asks) {
                    if ("OUT_OF_SCOPE".equals(r.label())) {
                        askedOos++;
                    } else if (off.name().equals(r.label())) {
                        askedNeedlessly++;
                    } else {
                        askedNeeded++;
                    }
                }

                boolean isOos = "OUT_OF_SCOPE".equals(r.label());
                if (isOos) {
                    oos++;
                    regexOnlyLeak += leaks(regexOnly);
                    offLeak += leaks(off);
                    enforceLeak += leaks(enforce);
                    askLeak += asks ? 0 : leaks(ask);
                } else {
                    inDomain++;
                    regexOnlyCorrect += regexOnly.name().equals(r.label()) ? 1 : 0;
                    offCorrect += off.name().equals(r.label()) ? 1 : 0;
                    enforceCorrect += enforce.name().equals(r.label()) ? 1 : 0;
                    askCorrect += !asks && ask.name().equals(r.label()) ? 1 : 0;
                }
                if (!off.equals(enforce) || (!isOos && !enforce.name().equals(r.label())) || (isOos && leaks(enforce) == 1)) {
                    report.append(String.format("  label=%-16s regex=%-16s off=%-16s enforce=%-16s | %s%n",
                            r.label(), regexOnly, off, enforce, r.text()));
                }
            }

            String summary = String.format(
                    "Held-out sentences: %d (%d in-domain, %d out-of-scope)%n"
                            + "In-domain routed correctly : regex-only %d/%d | off %d/%d | enforce %d/%d%n"
                            + "Out-of-scope leaked as action: regex-only %d/%d | off %d/%d | enforce %d/%d%n"
                            + "ASK mode: in-domain answered right without a question %d/%d | out-of-scope leaked %d/%d%n"
                            + "ASK mode questions: %d on misread in-domain, %d on correctly read in-domain (of %d), %d on out-of-scope%n"
                            + "Rows where a mode differs from the label or from OFF:%n%s",
                    rows.size(), inDomain, oos,
                    regexOnlyCorrect, inDomain, offCorrect, inDomain, enforceCorrect, inDomain,
                    regexOnlyLeak, oos, offLeak, oos, enforceLeak, oos,
                    askCorrect, inDomain, askLeak, oos,
                    askedNeeded, askedNeedlessly, offCorrect, askedOos, report);
            Files.createDirectories(Path.of("target"));
            Files.writeString(reportPath, summary);
            System.out.println(summary);

            if (!gate) {
                return;
            }
            assertThat(enforceCorrect).as("enforce in-domain correct").isGreaterThanOrEqualTo(offCorrect);
            assertThat(enforceLeak).as("enforce out-of-scope leaks").isLessThanOrEqualTo(offLeak);
        }
    }

    private static Final modelFinal(Analysis a) {
        String action = a.intent().action();
        if ("OUT_OF_SCOPE".equalsIgnoreCase(action)) {
            return Final.OUT_OF_SCOPE;
        }
        return a.intent().confidence() >= 0.45 ? Final.valueOf(NluRoutingPolicy.fromLabel(action).name()) : Final.UNKNOWN;
    }

    /** 1 when an out-of-scope sentence would trigger a banking action or a canned feature reply. */
    private static int leaks(Final f) {
        return f == Final.OUT_OF_SCOPE || f == Final.UNKNOWN ? 0 : 1;
    }
}
