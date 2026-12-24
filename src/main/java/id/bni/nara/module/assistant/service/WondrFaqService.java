package id.bni.nara.module.assistant.service;

import id.bni.nara.common.util.FuzzyMatchUtil;
import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.constants.AssistantMenuShortcutEnum;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.model.dto.response.AssistantNavigationPayload;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Local, zero-DB knowledge base retriever for BNI product and wondr/NARA feature FAQs.
 * Loads curated articles once from classpath {@code /nlu/wondr-faq.json} and ranks matches
 * deterministically with IDF-weighted token overlap + phrase boosts (sub-millisecond, zero hallucination).
 */
@Slf4j
@Service
public class WondrFaqService {

    private static final String FAQ_RESOURCE = "/nlu/wondr-faq.json";
    private static final double MIN_MATCH_SCORE = 3.2;
    private static final double MIN_DOMAIN_TOKEN_SCORE = 1.6;
    private static final double PHRASE_HIT_BONUS = 2.8;
    private static final double KEYWORD_TOKEN_WEIGHT = 1.8;
    private static final double QUESTION_TOKEN_WEIGHT = 1.0;

    private static final Pattern NON_ALNUM = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern ELONGATED = Pattern.compile("([\\p{L}])\\1{2,}");
    private static final Pattern EDUCATIONAL_SIGNAL = Pattern.compile(
            "(?i)\\b(?:apa\\s+(?:itu|sih|saja|aja)|bedanya|perbedaan|biaya|tarif|limit|syarat|cara(?:nya)?|"
                    + "gimana\\s+cara|bagaimana\\s+cara|kegunaan|fungsi|manfaat|keunggulan|kelebihan|"
                    + "info(?:rmasi)?|jelas(?:in|kan)|tentang|berapa\\s+(?:lama|biaya|tarif|limit|tenor|suku\\s+bunga|minimal|nomor)|"
                    + "call\\s*center|bni\\s+call|customer\\s+service|cs\\s+bni|apakah\\s+(?:aman|bisa|kena|boleh|semakin)|"
                    + "kapan\\s+pengeluaran|apa\\s+yang\\s+terjadi|kenapa\\s+tidak\\s+bisa)\\b"
    );

    private static final Set<String> STOPWORDS = Set.of(
            "apa", "itu", "sih", "saja", "aja", "yang", "di", "ke", "dari", "dan", "atau", "ya", "dong",
            "nih", "deh", "kak", "aku", "saya", "kamu", "gw", "gue", "ada", "bisa", "gimana", "bagaimana",
            "berapa", "untuk", "buat", "dengan", "pada", "adalah", "kalau", "kalo", "mau", "ingin", "coba",
            "tolong", "info", "informasi", "tanya", "jelasin", "jelaskan", "tentang", "soal", "nya", "ini",
            "gak", "ga", "gk", "nggak", "tidak", "apakah", "sama", "jadi", "kapan", "dimana", "mana",
            "lewat", "pakai", "pake", "bni", "wondr", "bank", "uang", "cara",
            "bulan", "bulanan", "hari", "harian", "tahun", "tahunan", "kali", "lama", "baru", "semua",
            "utama", "biasa", "nomor", "masuk", "keluar", "besar", "kecil", "cepat", "aman", "resmi"
    );

    private static final Map<String, String> SYNONYMS = Map.ofEntries(
            Map.entry("bifast", "bi fast"),
            Map.entry("cc", "kartu kredit"),
            Map.entry("va", "virtual account"),
            Map.entry("tarif", "biaya"),
            Map.entry("admin", "biaya"),
            Map.entry("tf", "transfer"),
            Map.entry("trf", "transfer"),
            Map.entry("ewallet", "ewallet"),
            Map.entry("topup", "top up"),
            Map.entry("cs", "customer service"),
            Map.entry("mic", "suara"),
            Map.entry("mikrofon", "suara"),
            Map.entry("voice", "suara"),
            Map.entry("revisi", "ubah"),
            Map.entry("poin", "poin"),
            Map.entry("point", "poin"),
            Map.entry("badge", "lencana"),
            Map.entry("norek", "rekening")
    );

    public record FaqArticle(
            String id,
            String category,
            String title,
            List<String> questions,
            List<String> keywords,
            String answer,
            List<String> shortcutMenus
    ) {
    }

    public record FaqMatch(FaqArticle article, double score) {
    }

    private record IndexedArticle(
            FaqArticle article,
            List<String> normalizedPhrases,
            Set<String> keywordTokens,
            Set<String> bodyTokens
    ) {
    }

    private final List<IndexedArticle> index;
    private final Map<String, Double> idfByToken;
    private final Set<String> faqVocabulary;

    public WondrFaqService() {
        this(new ObjectMapper());
    }

    @Autowired
    public WondrFaqService(ObjectMapper objectMapper) {
        List<FaqArticle> articles = loadArticles(objectMapper);
        this.index = articles.stream().map(WondrFaqService::indexArticle).toList();
        this.idfByToken = computeIdf(this.index);
        this.faqVocabulary = Set.copyOf(this.idfByToken.keySet());
        log.info("WondrFaqService loaded {} curated FAQ articles from {}", this.index.size(), FAQ_RESOURCE);
    }

    public boolean isEducationalQuestion(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        return EDUCATIONAL_SIGNAL.matcher(message).find();
    }

    public Optional<FaqMatch> findBestMatch(String message) {
        if (message == null || message.isBlank() || index.isEmpty()) {
            return Optional.empty();
        }
        String normalizedQuery = normalizePhrase(message);
        Set<String> rawTokens = tokenizeMeaningful(normalizedQuery);
        if (rawTokens.isEmpty()) {
            return Optional.empty();
        }
        // Light typo recovery (edit distance 1, same first letter, >= 5 chars) against FAQ vocabulary only.
        Set<String> queryTokens = new HashSet<>(rawTokens.size());
        StringBuilder fuzzyQueryBuilder = new StringBuilder();
        for (String tok : normalizedQuery.split("\\s+")) {
            String fixed = tok;
            if (tok.length() >= 5 && !STOPWORDS.contains(tok) && !faqVocabulary.contains(tok)) {
                fixed = FuzzyMatchUtil.closestUnique(tok, faqVocabulary, 1)
                        .filter(cand -> cand.charAt(0) == tok.charAt(0))
                        .orElse(tok);
            }
            if (!fuzzyQueryBuilder.isEmpty()) {
                fuzzyQueryBuilder.append(' ');
            }
            fuzzyQueryBuilder.append(fixed);
            if (fixed.length() >= 2 && !STOPWORDS.contains(fixed)) {
                queryTokens.add(fixed);
            }
        }
        String fuzzyNormalizedQuery = fuzzyQueryBuilder.toString();

        IndexedArticle bestArticle = null;
        double bestScore = 0.0;

        for (IndexedArticle entry : index) {
            double phraseScore = 0.0;
            int phraseHits = 0;
            for (String phrase : entry.normalizedPhrases()) {
                if (phrase.length() >= 4
                        && (containsWholePhrase(normalizedQuery, phrase) || containsWholePhrase(fuzzyNormalizedQuery, phrase))) {
                    phraseHits++;
                    int wordCount = phrase.split(" ").length;
                    phraseScore += PHRASE_HIT_BONUS * (wordCount >= 2 ? 1.35 : 0.9);
                }
            }

            double tokenScore = 0.0;
            int keywordHits = 0;
            int totalTokenHits = 0;
            for (String token : queryTokens) {
                double idf = idfByToken.getOrDefault(token, 1.0);
                if (entry.keywordTokens().contains(token)) {
                    tokenScore += idf * KEYWORD_TOKEN_WEIGHT;
                    keywordHits++;
                    totalTokenHits++;
                } else if (entry.bodyTokens().contains(token)) {
                    tokenScore += idf * QUESTION_TOKEN_WEIGHT;
                    totalTokenHits++;
                }
            }

            if (phraseHits == 0 && (keywordHits == 0 || totalTokenHits < 2)) {
                continue;
            }
            if (phraseHits == 0 && tokenScore < MIN_DOMAIN_TOKEN_SCORE) {
                continue;
            }

            double totalScore = phraseScore + tokenScore;
            if (totalScore > bestScore) {
                bestScore = totalScore;
                bestArticle = entry;
            }
        }

        if (bestArticle == null || bestScore < MIN_MATCH_SCORE) {
            return Optional.empty();
        }
        return Optional.of(new FaqMatch(bestArticle.article(), bestScore));
    }

    /**
     * Formats the matched FAQ article into an existing {@link AssistantChatResponse} contract:
     * {@code NAVIGATION} when available app menu shortcuts are attached, otherwise {@code GENERAL_HELP}.
     */
    public Optional<AssistantChatResponse> findAnswerResponse(String message) {
        return findBestMatch(message).map(match -> toChatResponse(match.article()));
    }

    public AssistantChatResponse toChatResponse(FaqArticle article) {
        List<AssistantNavigationPayload.Shortcut> shortcuts = resolveShortcuts(article.shortcutMenus());
        if (!shortcuts.isEmpty()) {
            AssistantNavigationPayload payload = new AssistantNavigationPayload(
                    AssistantIntentTypeEnum.NAVIGATION.name(),
                    shortcuts
            );
            return AssistantChatResponse.of(null, AssistantIntentTypeEnum.NAVIGATION, article.answer(), payload);
        }
        return AssistantChatResponse.textOnly(null, AssistantIntentTypeEnum.GENERAL_HELP, article.answer());
    }

    private static List<AssistantNavigationPayload.Shortcut> resolveShortcuts(List<String> menuIds) {
        if (menuIds == null || menuIds.isEmpty()) {
            return List.of();
        }
        List<AssistantNavigationPayload.Shortcut> out = new ArrayList<>();
        for (String id : menuIds) {
            if (id == null || id.isBlank()) {
                continue;
            }
            try {
                AssistantMenuShortcutEnum menu = AssistantMenuShortcutEnum.valueOf(id.trim().toUpperCase(Locale.ROOT));
                if (menu.isAvailable()) {
                    out.add(new AssistantNavigationPayload.Shortcut(menu.name(), menu.getLabel()));
                }
            } catch (IllegalArgumentException ignored) {
                // Ignore unknown menu ids defensively.
            }
            if (out.size() >= 3) {
                break;
            }
        }
        return List.copyOf(out);
    }

    private static List<FaqArticle> loadArticles(ObjectMapper objectMapper) {
        try (InputStream in = WondrFaqService.class.getResourceAsStream(FAQ_RESOURCE)) {
            if (in == null) {
                log.warn("FAQ catalog resource {} not found; WondrFaqService disabled.", FAQ_RESOURCE);
                return List.of();
            }
            return List.copyOf(objectMapper.readValue(in, new TypeReference<List<FaqArticle>>() {
            }));
        } catch (Exception ex) {
            log.warn("Failed to load FAQ catalog {}: {}", FAQ_RESOURCE, ex.getMessage());
            return List.of();
        }
    }

    private static IndexedArticle indexArticle(FaqArticle article) {
        Set<String> phrases = new LinkedHashSet<>();
        Set<String> keywordTokens = new HashSet<>();
        Set<String> bodyTokens = new HashSet<>();

        if (article.keywords() != null) {
            for (String kw : article.keywords()) {
                String norm = normalizePhrase(kw);
                if (!norm.isBlank()) {
                    phrases.add(norm);
                    keywordTokens.addAll(tokenizeMeaningful(norm));
                }
            }
        }
        if (article.title() != null) {
            String normTitle = normalizePhrase(article.title());
            bodyTokens.addAll(tokenizeMeaningful(normTitle));
        }
        if (article.questions() != null) {
            for (String q : article.questions()) {
                bodyTokens.addAll(tokenizeMeaningful(normalizePhrase(q)));
            }
        }
        return new IndexedArticle(article, List.copyOf(phrases), Set.copyOf(keywordTokens), Set.copyOf(bodyTokens));
    }

    private static Map<String, Double> computeIdf(List<IndexedArticle> articles) {
        int n = articles.size();
        if (n == 0) {
            return Collections.emptyMap();
        }
        Map<String, Integer> docFreq = new HashMap<>();
        for (IndexedArticle a : articles) {
            Set<String> all = new HashSet<>(a.keywordTokens());
            all.addAll(a.bodyTokens());
            for (String tok : all) {
                docFreq.merge(tok, 1, Integer::sum);
            }
        }
        Map<String, Double> idf = new HashMap<>();
        for (Map.Entry<String, Integer> e : docFreq.entrySet()) {
            double val = Math.log((n + 1.0) / (e.getValue() + 1.0)) + 1.0;
            idf.put(e.getKey(), val);
        }
        return Collections.unmodifiableMap(idf);
    }

    static String normalizePhrase(String raw) {
        if (raw == null) {
            return "";
        }
        String cleaned = NON_ALNUM.matcher(raw.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
        if (cleaned.isEmpty()) {
            return "";
        }
        String[] parts = cleaned.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            String collapsed = ELONGATED.matcher(p).replaceAll("$1");
            String stem = stripPossessive(collapsed);
            String mapped = SYNONYMS.getOrDefault(stem, stem);
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(mapped);
        }
        return sb.toString();
    }

    static Set<String> tokenizeMeaningful(String normalizedPhrase) {
        if (normalizedPhrase == null || normalizedPhrase.isBlank()) {
            return Set.of();
        }
        Set<String> tokens = new HashSet<>();
        for (String tok : normalizedPhrase.split("\\s+")) {
            if (tok.length() >= 2 && !STOPWORDS.contains(tok)) {
                tokens.add(tok);
            }
        }
        return tokens;
    }

    private static String stripPossessive(String token) {
        if (token.length() >= 5 && (token.endsWith("nya") || token.endsWith("ku") || token.endsWith("mu"))) {
            if (token.endsWith("nya")) {
                return token.substring(0, token.length() - 3);
            }
            return token.substring(0, token.length() - 2);
        }
        return token;
    }

    private static boolean containsWholePhrase(String haystack, String needle) {
        int idx = haystack.indexOf(needle);
        while (idx >= 0) {
            boolean leftOk = idx == 0 || haystack.charAt(idx - 1) == ' ';
            int end = idx + needle.length();
            boolean rightOk = end == haystack.length() || haystack.charAt(end) == ' ';
            if (leftOk && rightOk) {
                return true;
            }
            idx = haystack.indexOf(needle, idx + 1);
        }
        return false;
    }
}
