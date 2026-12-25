package id.bni.nara.common.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses amounts spoken or typed as Indonesian number words ("dua ratus lima puluh ribu",
 * "seratus lima puluh ribu", "dua setengah juta", "gopek") into rupiah.
 *
 * <p>Digit forms ("500rb", "1,5 jt", "Rp 250.000") are handled by the callers; this class only
 * understands words. It is deliberately strict: an invalid or ambiguous sequence yields no amount
 * rather than a guess, because the caller treats "no amount" as "ask the user".
 */
public final class IndonesianNumberParser {

    /** A recognised amount phrase inside the text: character range plus its value in rupiah. */
    public record Span(int start, int end, long value) {
    }

    private static final Pattern TOKEN = Pattern.compile("\\p{L}+|\\d+");

    private static final Map<String, Long> DIGIT_WORDS = Map.of(
            "satu", 1L, "dua", 2L, "tiga", 3L, "empat", 4L, "lima", 5L,
            "enam", 6L, "tujuh", 7L, "delapan", 8L, "sembilan", 9L
    );

    /**
     * Slang amounts that stand on their own. gopek/cepek/gocap keep their established in-app meaning
     * (500rb/100rb/50rb, the confirmation card shows the figure); the "-ceng" family is unambiguous.
     */
    private static final Map<String, Long> COLLOQUIAL = Map.of(
            "gopek", 500_000L, "cepek", 100_000L, "gocap", 50_000L,
            "seceng", 1_000L, "noceng", 2_000L, "goceng", 5_000L, "ceban", 10_000L, "goban", 50_000L
    );

    private static final Set<String> STRUCTURE_WORDS = Set.of(
            "sepuluh", "sebelas", "belas", "puluh", "ratus", "seratus",
            "ribu", "seribu", "juta", "sejuta", "miliar", "milyar", "setengah"
    );

    private static final long MAX_AMOUNT = 99_999_999_999L;

    private IndonesianNumberParser() {
    }

    /** All amount phrases found in {@code text}, in order. Case-insensitive. */
    public static List<Span> findAmountSpans(String text) {
        List<Span> spans = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return spans;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        List<int[]> tokens = new ArrayList<>();
        List<String> words = new ArrayList<>();
        Matcher m = TOKEN.matcher(lower);
        while (m.find()) {
            List<String> parts = splitJoinedNumberWord(m.group());
            int at = m.start();
            for (String part : parts) {
                tokens.add(new int[]{at, at + part.length()});
                words.add(part);
                at += part.length();
            }
        }

        int i = 0;
        while (i < words.size()) {
            String w = words.get(i);
            Long colloquial = COLLOQUIAL.get(w);
            if (colloquial != null) {
                spans.add(new Span(tokens.get(i)[0], tokens.get(i)[1], colloquial));
                i++;
                continue;
            }
            if (!isNumberWord(w)) {
                i++;
                continue;
            }
            int j = i;
            while (j + 1 < words.size()
                    && isNumberWord(words.get(j + 1))
                    && onlyWhitespaceBetween(lower, tokens.get(j)[1], tokens.get(j + 1)[0])) {
                j++;
            }
            Long value = evalRun(words.subList(i, j + 1));
            if (value != null) {
                spans.add(new Span(tokens.get(i)[0], tokens.get(j)[1], value));
            }
            i = j + 1;
        }
        return spans;
    }

    /** Text with every recognised amount phrase removed (replaced by a space). */
    public static String stripAmountPhrases(String text) {
        return replaceAmountPhrases(text, " ");
    }

    public static String replaceAmountPhrases(String text, String replacement) {
        List<Span> spans = findAmountSpans(text);
        if (spans.isEmpty()) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        int cursor = 0;
        for (Span s : spans) {
            out.append(text, cursor, s.start()).append(replacement);
            cursor = s.end();
        }
        out.append(text, cursor, text.length());
        return out.toString();
    }

    /**
     * Speech-to-text often joins number words: "limapuluh" -> [lima, puluh], "duaratusribu" -> [dua, ratus, ribu].
     * A word is split only when it is made entirely of two or more number words; anything else stays whole.
     */
    public static List<String> splitJoinedNumberWord(String w) {
        if (isNumberWord(w) || COLLOQUIAL.containsKey(w) || w.length() < 6 || !Character.isLetter(w.charAt(0))) {
            return List.of(w);
        }
        List<String> parts = splitInto(w, 0);
        return parts != null && parts.size() >= 2 ? parts : List.of(w);
    }

    private static List<String> splitInto(String w, int from) {
        if (from == w.length()) {
            return new ArrayList<>();
        }
        for (int end = w.length(); end > from; end--) {
            String head = w.substring(from, end);
            if (isNumberWord(head)) {
                List<String> rest = splitInto(w, end);
                if (rest != null) {
                    rest.addFirst(head);
                    return rest;
                }
            }
        }
        return null;
    }

    private static boolean isNumberWord(String w) {
        return DIGIT_WORDS.containsKey(w) || STRUCTURE_WORDS.contains(w);
    }

    private static boolean onlyWhitespaceBetween(String s, int from, int to) {
        for (int k = from; k < to; k++) {
            if (!Character.isWhitespace(s.charAt(k))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Evaluates one run of consecutive number words, or returns null when it is not a valid amount
     * (no scale word, wrong order, dangling digit, ...).
     *
     * <p>{@code current} holds the sub-thousand group being built, {@code total} the groups already
     * closed by ribu/juta/miliar. Half-units ("dua setengah juta") are tracked in {@code half}.
     */
    private static Long evalRun(List<String> run) {
        long total = 0;
        long current = 0;
        long pending = 0;
        boolean half = false;
        boolean seenRibu = false;
        boolean seenJuta = false;
        boolean seenMiliar = false;
        boolean hasRatus = false;

        for (String t : run) {
            Long digit = DIGIT_WORDS.get(t);
            if (digit != null) {
                if (pending != 0) {
                    return null;
                }
                pending = digit;
                continue;
            }
            switch (t) {
                case "sepuluh", "sebelas" -> {
                    if (pending != 0 || current % 100 != 0) {
                        return null;
                    }
                    current += "sepuluh".equals(t) ? 10 : 11;
                }
                case "belas" -> {
                    if (pending == 0 || current % 100 != 0) {
                        return null;
                    }
                    current += 10 + pending;
                    pending = 0;
                }
                case "puluh" -> {
                    if (pending == 0 || current % 100 != 0) {
                        return null;
                    }
                    current += pending * 10;
                    pending = 0;
                }
                case "ratus" -> {
                    if (pending == 0 || current != 0) {
                        return null;
                    }
                    current += pending * 100;
                    pending = 0;
                    hasRatus = true;
                }
                case "seratus" -> {
                    if (pending != 0 || current != 0) {
                        return null;
                    }
                    current += 100;
                    hasRatus = true;
                }
                case "setengah" -> {
                    if (half) {
                        return null;
                    }
                    half = true;
                }
                case "ribu", "seribu" -> {
                    if (seenRibu) {
                        return null;
                    }
                    long group = current + pending;
                    if ("seribu".equals(t)) {
                        if (group != 0 || half) {
                            return null;
                        }
                        total += 1_000;
                    } else {
                        if (group == 0 && !half) {
                            return null;
                        }
                        total += (group * 2 + (half ? 1 : 0)) * 1_000 / 2;
                    }
                    current = 0;
                    pending = 0;
                    half = false;
                    seenRibu = true;
                }
                case "juta", "sejuta" -> {
                    if (seenRibu || seenJuta || seenMiliar) {
                        return null;
                    }
                    long group = current + pending;
                    if ("sejuta".equals(t)) {
                        if (group != 0 || half) {
                            return null;
                        }
                        total += 1_000_000;
                    } else {
                        if (group == 0 && !half) {
                            return null;
                        }
                        total += (group * 2 + (half ? 1 : 0)) * 1_000_000 / 2;
                    }
                    current = 0;
                    pending = 0;
                    half = false;
                    seenJuta = true;
                }
                case "miliar", "milyar" -> {
                    if (seenRibu || seenJuta || seenMiliar) {
                        return null;
                    }
                    long group = current + pending;
                    if (group == 0 && !half) {
                        return null;
                    }
                    total += (group * 2 + (half ? 1 : 0)) * 1_000_000_000L / 2;
                    current = 0;
                    pending = 0;
                    half = false;
                    seenMiliar = true;
                }
                default -> {
                    return null;
                }
            }
        }

        if (half) {
            return null;
        }
        boolean bigScale = seenRibu || seenJuta || seenMiliar;
        long leftover = current + pending;
        // "dua ribu lima" is not a valid way to say 2.005, so a lone trailing digit after a big scale is rejected.
        if (bigScale && current == 0 && pending > 0) {
            return null;
        }
        long value = total + leftover;
        if (!bigScale) {
            // Colloquial "dua ratus" / "seratus" in a transfer context means 200 rb / 100 rb.
            if (!hasRatus || value < 100 || value > 999) {
                return null;
            }
            value *= 1_000;
        }
        return value > 0 && value <= MAX_AMOUNT ? value : null;
    }
}
