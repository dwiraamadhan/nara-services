package id.bni.nara.module.assistant.parser;

import id.bni.nara.common.util.FuzzyMatchUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Resolves conversational recipient references (including sentences without "ke" or mild typos)
 * against the user's active RECIPIENTS rows using normalized token overlap and Levenshtein distance.
 */
@Component
public class RecipientSlotResolver {

    public record RecipientCandidate(String aliasName, String accountHolderName) {
    }

    private static final double MIN_MATCH_SCORE = 0.72;
    private static final double EPS = 1e-9;

    private static final Pattern AMOUNT_UNIT = Pattern.compile(
            "(?:rp\\s*)?\\d+(?:[.,]\\d+)?\\s*(?:rb|rbu|ribu|rebu|k|jt|jeti|juta)?\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-zA-Z\\s]");

    private static final Set<String> STOPWORDS = Set.of(
            "eh", "bro", "kak", "min", "tolong", "bantu", "bantuin", "coba", "minta", "dong", "ya",
            "nih", "sih", "deh", "yuk", "sekarang", "cepat", "cepet", "langsung", "aja", "dulu",
            "mau", "pengen", "ingin", "butuh", "kirim", "kirimin", "kirimkan", "krm", "transfer",
            "transferin", "transferkan", "trnsfer", "tf", "trf", "kasih", "kasihin", "ngasih",
            "oper", "operin", "salurin", "pindahin", "setor", "setorin", "bayar", "bayarin",
            "lunasi", "balikin", "gantiin", "talangin", "drop", "anterin", "cairin", "lepas",
            "ke", "buat", "untuk", "kepada", "sama", "nya", "si", "pak", "bu", "mas", "mbak", "om",
            "uang", "duit", "dana", "saldo", "nominal", "sebesar", "senilai", "rupiah", "rekening",
            "akun", "aku", "saya", "ku", "mu", "ini", "itu", "yang", "dari", "dan", "atau",
            "utang", "makan", "jajan", "belanja", "kos", "kosan", "patungan", "hadiah", "bensin",
            "sejuta", "seratus", "setengah", "cepek", "gocap", "gopek", "seceng", "noceng", "goceng", "ceban", "goban", "seperempat",
            "satu", "dua", "tiga", "empat", "lima", "enam", "tujuh", "delapan", "sembilan", "sepuluh",
            "puluh", "ratus", "ribu", "juta", "belas", "sebelas", "seribu", "miliar", "milyar",
            "bni", "bca", "mandiri", "bri", "cimb", "permata", "bsi"
    );

    private final JdbcTemplate jdbcTemplate;

    public RecipientSlotResolver(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Queries active RECIPIENTS for {@code userId} and resolves the best matching query term.
     */
    public Optional<String> resolveAliasForUser(String userId, String message) {
        if (userId == null || userId.isBlank() || message == null || message.isBlank()) {
            return Optional.empty();
        }
        List<RecipientCandidate> candidates = jdbcTemplate.query(
                """
                SELECT alias_name, account_holder_name
                FROM RECIPIENTS
                WHERE user_id = ? AND deleted_at IS NULL
                ORDER BY is_saved DESC, last_transferred_at DESC NULLS LAST
                """,
                (rs, rowNum) -> new RecipientCandidate(rs.getString("alias_name"), rs.getString("account_holder_name")),
                userId
        );
        return resolveAliasFromCandidates(message, candidates);
    }

    /**
     * Pure matching helper: scores cleaned message tokens against recipient aliases and holder names.
     * Returns the matched canonical token (e.g. "Siti") when exact token overlap occurs so downstream
     * LIKE queries preserve multi-recipient disambiguation, or the candidate's full alias/holder name
     * when a fuzzy/typo single match is resolved.
     */
    public Optional<String> resolveAliasFromCandidates(String message, List<RecipientCandidate> candidates) {
        if (message == null || message.isBlank() || candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        List<String> msgTokens = extractCandidateTokens(message);
        if (msgTokens.isEmpty()) {
            return Optional.empty();
        }

        double bestScore = 0.0;
        String bestExactToken = null;
        String bestCandidateQuery = null;
        String bestMatchedToken = null;
        int candidatesAtBest = 0;

        for (RecipientCandidate cand : candidates) {
            List<String> nameTokens = new ArrayList<>();
            if (cand.aliasName() != null) {
                nameTokens.addAll(tokenizeName(cand.aliasName()));
            }
            if (cand.accountHolderName() != null) {
                nameTokens.addAll(tokenizeName(cand.accountHolderName()));
            }
            if (nameTokens.isEmpty()) {
                continue;
            }

            double candidateBest = 0.0;
            String candidateMatchedToken = null;
            int exactHits = 0;

            for (String mTok : msgTokens) {
                for (String nTok : nameTokens) {
                    double sim = tokenSimilarity(mTok, nTok);
                    if (mTok.equals(nTok)) {
                        exactHits++;
                    }
                    if (sim > candidateBest) {
                        candidateBest = sim;
                        candidateMatchedToken = nTok;
                    }
                }
            }

            double finalScore = Math.min(1.0 + (Math.max(0, exactHits - 1) * 0.1), candidateBest + (exactHits > 1 ? 0.1 : 0.0));
            if (finalScore + EPS < MIN_MATCH_SCORE) {
                continue;
            }
            if (finalScore > bestScore + EPS) {
                bestScore = finalScore;
                boolean isExact = candidateBest >= 0.999;
                bestExactToken = isExact ? candidateMatchedToken : null;
                bestMatchedToken = candidateMatchedToken;
                bestCandidateQuery = (cand.aliasName() != null && !cand.aliasName().isBlank())
                        ? cand.aliasName().trim()
                        : cand.accountHolderName().trim();
                candidatesAtBest = 1;
            } else if (Math.abs(finalScore - bestScore) <= EPS) {
                candidatesAtBest++;
            }
        }

        if (bestScore + EPS < MIN_MATCH_SCORE) {
            return Optional.empty();
        }
        // Returning matched canonical token on exact hit preserves AssistantService disambiguation
        // (e.g. "siti" -> matches both "Siti Rahmawati" & "Siti Aminah"), while fuzzy typo resolves cleanly.
        // A fuzzy typo that fits several recipients equally well ("anid" vs two "Andi" contacts) also
        // returns the shared name token so the user still has to pick, instead of silently taking the first.
        if (bestExactToken != null) {
            return Optional.of(bestExactToken);
        }
        return Optional.of(candidatesAtBest > 1 ? bestMatchedToken : bestCandidateQuery);
    }

    static List<String> extractCandidateTokens(String message) {
        String stripped = AMOUNT_UNIT.matcher(message.toLowerCase()).replaceAll(" ");
        stripped = NON_ALNUM.matcher(stripped).replaceAll(" ").trim();
        if (stripped.isEmpty()) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        for (String tok : stripped.split("\\s+")) {
            if (tok.length() >= 2 && !STOPWORDS.contains(tok)) {
                tokens.add(tok);
            }
        }
        return tokens;
    }

    private static List<String> tokenizeName(String raw) {
        String clean = NON_ALNUM.matcher(raw.toLowerCase()).replaceAll(" ").trim();
        if (clean.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String tok : clean.split("\\s+")) {
            if (tok.length() >= 2) {
                out.add(tok);
            }
        }
        return out;
    }

    private static double tokenSimilarity(String a, String b) {
        if (a.equals(b)) {
            return 1.0;
        }
        int minLen = Math.min(a.length(), b.length());
        int maxLen = Math.max(a.length(), b.length());
        double prefixScore = (minLen >= 3 && (a.startsWith(b) || b.startsWith(a)))
                ? 0.88 * ((double) minLen / maxLen)
                : 0.0;
        if (maxLen < 3) {
            return prefixScore;
        }
        // Edit score is checked even for prefix pairs: "andii" is 1 edit from "andi" (0.768) while
        // the prefix rule alone would only give 0.704 and miss the threshold.
        int dist = FuzzyMatchUtil.osaDistance(a, b);
        double ratio = 1.0 - ((double) dist / maxLen);
        double editScore = ratio + EPS >= 0.72 ? ratio * 0.96 : 0.0;
        return Math.max(prefixScore, editScore);
    }
}
