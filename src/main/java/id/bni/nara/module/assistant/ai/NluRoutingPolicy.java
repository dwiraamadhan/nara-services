package id.bni.nara.module.assistant.ai;

import id.bni.nara.module.assistant.ai.OnnxLocalNluProvider.InferenceDetail;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedAction;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.Tier0Result;

import java.util.Set;

/**
 * Decides who wins when the Tier-0 regex found an intent and the ONNX model also has an opinion.
 *
 * <p>Why this exists: a keyword regex cannot tell "bayar utang ke hendra 400k" (transfer) from
 * "bayar gopay" (top-up), or "berapa jarak ke bulan" from "berapa pengeluaranku". Measured on the
 * training dataset, Tier-0 alone routes roughly 1 in 10 in-domain sentences to the wrong intent,
 * while the model is wrong on about 1 in 100 of held-out sentences.
 *
 * <p>Rules, in order:
 * <ol>
 *   <li>The model only counts when it is confident: gate {@code ACCEPTED} for a domain class, or an
 *       {@code OUT_OF_SCOPE} prediction with p1 &gt;= {@link #OOS_TRUST_P1}. Low-confidence results
 *       abstain, and Tier-0 stands.</li>
 *   <li>A complete Tier-0 command ("transfer ke X 200rb", "isi gopay 50rb") is never overruled; it
 *       carries more evidence than the sentence-level classifier.</li>
 *   <li>A Quest word is not turned into a mutation or spending check.</li>
 *   <li>Otherwise a confident domain label that differs from Tier-0 replaces it.</li>
 *   <li>Otherwise a confident OUT_OF_SCOPE rejects the message, except a transfer naming a one-word
 *       recipient ("kirim ke yoga"): the contact list decides, an unknown name gets "not found", and no
 *       draft exists without an amount. A question about past transfers is kept as well. Model 2.0 and older
 *       also reject casual Quest questions ("lencana baru apa yang kebuka", OOS 0.91); newer ones do not.</li>
 * </ol>
 * Split-bill and recurring (not model classes) are only ever rejected, never replaced.
 */
public final class NluRoutingPolicy {

    /** Minimum probability for trusting an OUT_OF_SCOPE prediction against a Tier-0 hit. */
    public static final double OOS_TRUST_P1 = 0.90;

    private static final Set<ParsedAction> READ_ONLY =
            Set.of(ParsedAction.MUTATION_QUERY, ParsedAction.SPENDING_ANOMALY, ParsedAction.QUEST_PROGRESS);

    public enum Outcome { KEEP_TIER0, OVERRIDE_ACTION, REJECT_OUT_OF_SCOPE }

    public record Decision(Outcome outcome, ParsedAction action, String reason) {
        public boolean changesRouting() {
            return outcome != Outcome.KEEP_TIER0;
        }
    }

    private NluRoutingPolicy() {
    }

    /** Mode ASK: false when both readings only show data, so following the model costs nothing if it is wrong. */
    public static boolean needsUserChoice(ParsedAction tier0, Decision decision) {
        return decision.outcome() == Outcome.OVERRIDE_ACTION
                && !(READ_ONLY.contains(tier0) && READ_ONLY.contains(decision.action()));
    }

    /** Only meaningful when {@code tier0.action()} is not UNKNOWN; UNKNOWN keeps its original fallback path. */
    public static Decision decide(Tier0Result tier0, InferenceDetail model) {
        ParsedAction t = tier0.action();
        if (model == null || t == ParsedAction.UNKNOWN) {
            return keep(t, model == null ? "NO_MODEL" : "TIER0_UNKNOWN");
        }

        boolean accepted = "ACCEPTED".equals(model.reason()) && !"OUT_OF_SCOPE".equals(model.gatedLabel());
        boolean oosStrong = "OOS_CLASS_PREDICTED".equals(model.reason()) && model.p1() >= OOS_TRUST_P1;
        if (!accepted && !oosStrong) {
            return keep(t, "MODEL_ABSTAINED:" + model.reason());
        }

        boolean modelHasNoClassForTier0 = t == ParsedAction.SPLIT_BILL || t == ParsedAction.RECURRING;
        if (accepted) {
            ParsedAction modelAction = fromLabel(model.gatedLabel());
            if (modelAction == t) {
                return keep(t, "AGREE");
            }
            // "voucher", "misi", "lencana" name a feature; words like "belanja" next to them only say what it is for.
            if (t == ParsedAction.QUEST_PROGRESS && READ_ONLY.contains(modelAction)) {
                return keep(t, "TIER0_QUEST_WORD");
            }
            if (modelHasNoClassForTier0 || isCompleteCommand(tier0)) {
                return keep(t, modelHasNoClassForTier0 ? "TIER0_NOT_A_MODEL_CLASS" : "TIER0_COMPLETE_COMMAND");
            }
            return new Decision(Outcome.OVERRIDE_ACTION, modelAction, "MODEL_" + model.gatedLabel() + "_OVER_" + t);
        }

        if (isCompleteCommand(tier0)) {
            return keep(t, "TIER0_COMPLETE_COMMAND");
        }
        if (t == ParsedAction.TRANSFER && tier0.recipientAlias() != null && tier0.recipientAlias().trim().matches("\\p{L}+")) {
            return keep(t, "TIER0_NAMED_RECIPIENT");
        }
        if (t == ParsedAction.MUTATION_QUERY && isTransferHistory(tier0)) {
            return keep(t, "TIER0_TRANSFER_HISTORY");
        }
        return new Decision(Outcome.REJECT_OUT_OF_SCOPE, ParsedAction.UNKNOWN, "MODEL_OOS_OVER_" + t);
    }

    /** "kapan terakhir gw transfer ke andi": naming past transfers is banking for sure, and the answer is read-only. */
    private static boolean isTransferHistory(Tier0Result r) {
        return r.mutationCriteria() != null && r.mutationCriteria().categoryCode() != null
                && r.mutationCriteria().categoryCode().endsWith("_TRANSFER");
    }

    /** Transfer with recipient and amount, top-up with a named e-wallet, or a question about one transaction's amount. */
    static boolean isCompleteCommand(Tier0Result r) {
        return switch (r.action()) {
            case TRANSFER -> r.recipientAlias() != null && r.amount() != null;
            case TOPUP_EWALLET -> r.ewalletProvider() != null;
            case MUTATION_QUERY -> r.mutationCriteria() != null && r.mutationCriteria().exactAmount() != null;
            default -> false;
        };
    }

    public static ParsedAction fromLabel(String label) {
        if (label == null) {
            return ParsedAction.UNKNOWN;
        }
        return switch (label.trim().toUpperCase()) {
            case "TRANSFER" -> ParsedAction.TRANSFER;
            case "TOPUP_EWALLET", "TOPUP_BILL" -> ParsedAction.TOPUP_EWALLET;
            case "MUTATION_QUERY" -> ParsedAction.MUTATION_QUERY;
            case "SPENDING_ANOMALY" -> ParsedAction.SPENDING_ANOMALY;
            case "QUEST_PROGRESS" -> ParsedAction.QUEST_PROGRESS;
            default -> ParsedAction.UNKNOWN;
        };
    }

    private static Decision keep(ParsedAction t, String reason) {
        return new Decision(Outcome.KEEP_TIER0, t, reason);
    }
}
