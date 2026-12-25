package id.bni.nara.module.assistant.parser;

import id.bni.nara.common.util.FuzzyMatchUtil;
import id.bni.nara.common.util.IndonesianNumberParser;
import id.bni.nara.common.util.WibTimeUtil;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class Tier0IndonesianParser {

    public enum ParsedAction {
        TRANSFER,
        TOPUP_EWALLET,
        MUTATION_QUERY,
        SPENDING_ANOMALY,
        QUEST_PROGRESS,
        SPLIT_BILL,
        RECURRING,
        NAVIGATE,
        UNKNOWN
    }

    /**
     * Mutation query filters. {@code period} (YYYY-MM) is used for month questions. When the user asks
     * for a shorter window ("hari ini", "kemarin", "minggu ini", "7 hari terakhir") {@code startInclusive}
     * is set (and {@code endExclusive} when the window is closed), following the presets of the
     * transactions module (TransactionsService: TODAY, LAST_7_DAYS, LAST_30_DAYS, LAST_3_MONTHS).
     * {@code exactAmount} is set when the user asks what one transaction of that amount was.
     */
    public record ParsedMutationCriteria(
            String period,
            String periodLabel,
            String categoryCode,
            String categoryLabel,
            String keywordFilter,
            boolean isIncomeQuery,
            OffsetDateTime startInclusive,
            OffsetDateTime endExclusive,
            Long exactAmount
    ) {
        public ParsedMutationCriteria(String period, String periodLabel, String categoryCode, String categoryLabel,
                                      String keywordFilter, boolean isIncomeQuery,
                                      OffsetDateTime startInclusive, OffsetDateTime endExclusive) {
            this(period, periodLabel, categoryCode, categoryLabel, keywordFilter, isIncomeQuery,
                    startInclusive, endExclusive, null);
        }

        public ParsedMutationCriteria(String period, String periodLabel, String categoryCode,
                                      String categoryLabel, String keywordFilter, boolean isIncomeQuery) {
            this(period, periodLabel, categoryCode, categoryLabel, keywordFilter, isIncomeQuery, null, null);
        }

        public boolean hasDateRange() {
            return startInclusive != null;
        }

        ParsedMutationCriteria withRange(String newPeriod, String label, OffsetDateTime start, OffsetDateTime end) {
            return new ParsedMutationCriteria(newPeriod, label, categoryCode, categoryLabel, keywordFilter,
                    isIncomeQuery, start, end, exactAmount);
        }
    }

    private record DateWindow(String label, OffsetDateTime start, OffsetDateTime end) {
    }

    public record Tier0Result(
            ParsedAction action,
            Long amount,
            String recipientAlias,
            String ewalletProvider,
            String ewalletHint,
            ParsedMutationCriteria mutationCriteria
    ) {}

    private static final Pattern UNIT_AMOUNT = Pattern.compile(
            "(?:rp\\s*)?(\\d+(?:[.,]\\d+)?)\\s*(rb|rbu|ribu|rebu|k|jt|jeti|juta)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern PLAIN_AMOUNT = Pattern.compile(
            "(?:rp\\.?\\s*)?(\\d{1,3}(?:\\.\\d{3})+|\\d{4,11})(?:,-|,00)?\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern FILLER_WORDS = Pattern.compile(
            "\\b(mau|tolong|coba|dong|ya|yah|aja|deh|sih|nih|dulu|sekarang|sebesar|senilai|nominal|rupiah"
                    // When it happens is never part of the name: "ke bapak 300rb skrg".
                    + "|skrg|skr|skrng|tadi|td|barusan|kemarin|kemaren|kmrn|(?:hari|pagi|siang|sore|malam)\\s+ini"
                    + "|segera|please|pls|plis)\\b",
            Pattern.CASE_INSENSITIVE
    );
    /** Stands where an amount was: a name never continues past it ("ke rina 75000 makan siang" is "rina"). */
    private static final String AMOUNT_MARK = " | ";
    private static final Pattern RECIPIENT_KE = Pattern.compile(
            // "buat/untuk" names the recipient only right after the verb; later it is the purpose ("50rb untuk jajan").
            "(?:(?:transfer|kirim|tf|trf)\\w*\\s+(?:buat|untuk)|\\bke)\\s+([a-zA-Z\\s]{2,30})",
            Pattern.CASE_INSENSITIVE
    );
    /** Words that follow a transfer verb without being a recipient: "kirim duit", "transfer lagi". */
    private static final Set<String> NOT_A_NAME_AFTER_VERB = Set.of(
            "duit", "uang", "dana", "saldo", "lagi", "pakai", "pake", "via", "lewat", "dari", "sama", "juga", "dong",
            "ke", "buat", "untuk", "terakhir", "ulang", "seperti", "kayak", "kaya"
    );
    /** "ke siti buat bayar utang" / "ke siti kayak kemarin": what follows the name is context, not part of the name. */
    private static final Pattern TRAILING_PURPOSE = Pattern.compile(
            "\\s+(?:buat|untuk|utk|bwt|soalnya|karena|krn|biar|sama\\s+(?:kayak|kaya|seperti)|kayak|kaya|seperti|terakhir|lagi)\\b.*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REPEAT_INTENT = Pattern.compile(
            "\\b(?:ulangi|ulangin|repeat|sama\\s+(?:kayak|seperti|kaya)\\s+(?:terakhir|kemarin|kemaren|sebelumnya|minggu\\s+lalu|bulan\\s+lalu)"
                    + "|(?:kayak|kaya|seperti)\\s+(?:terakhir|kemarin|kemaren|biasa|sebelumnya|minggu\\s+lalu|bulan\\s+lalu)"
                    + "|(?:transfer|kiriman|top\\s*-?up|isi\\s+ulang)\\s+terakhir)\\b",
            Pattern.CASE_INSENSITIVE
    );
    /** "tf moci 200rb", "kirimin uang moci 50rb": the name right after the verb when there is no "ke". */
    private static final Pattern RECIPIENT_AFTER_VERB = Pattern.compile(
            "\\b(?:transfer(?:in|kan)?|kirim(?:in|kan)?|ngirim(?:in)?|tf(?:in|kan)?|trf(?:in)?)\\s+"
                    + "(?:(?:duit|uang|dana)\\s+)?([a-zA-Z][a-zA-Z\\s]{1,29})",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern P_QUEST = Pattern.compile(
            "\\b(quest|tantangan|progres|badge|lencana|voucher|reward|hadiah"
                    // "misi" alone is also short for "permisi", so it needs an owner or a quest word.
                    + "|misi(?:ku|\\s+(?:aku|saya|hemat|harian|mingguan|hari\\s+ini)))\\b");
    private static final Pattern P_SPLIT = Pattern.compile("\\b(split\\s*bill|patungan|bagi\\s*tagihan)\\b");
    /** "operin gocap ke bagus buat patungan galon": the cost is shared, but the message pays one named person. */
    private static final Pattern P_ONE_PAYEE = Pattern.compile("\\bke\\s+\\p{L}{2,}");
    private static final Pattern P_SPLIT_GROUP = Pattern.compile(
            "\\b(?:dan|sama|bareng|bagi|dibagi|orang|org|masing|rata|semua|teman-?teman|temen-?temen"
                    + "|ber(?:dua|tiga|empat|lima|enam|tujuh|delapan|sembilan|sepuluh))\\b|\\bke\\s+\\p{L}+\\s*[,&]\\s*\\p{L}");
    private static final Pattern P_RECUR = Pattern.compile("\\b(ingatkan|jadwal|jadwalkan|jadwalin|rutin|tiap\\s+tanggal|setiap\\s+tanggal|tiap\\s+bulan|setiap\\s+bulan|tiap\\s+minggu)\\b");
    private static final Pattern P_ANOMALY = Pattern.compile("\\b(bengkak|boros|lonjakan|melonjak|anomali|kenapa.*naik|kenapa.*banyak|kebocoran)\\b");
    /** Words that alone mean "show me my transactions". */
    private static final Pattern P_MUTATION_STRONG = Pattern.compile(
            "\\b(habis berapa|pengeluaran\\w*|pemasukan\\w*|mutasi|transaksi|jajan|riwayat|uang masuk|uang keluar)\\b");
    /**
     * Words that only count together with a money word: "berapa jarak ke bulan" is not a mutation query.
     * "saldo" is not one of them: "cek saldo" asks for the balance (menu shortcut), not for spending.
     */
    private static final Pattern P_MUTATION_WEAK = Pattern.compile("\\b(berapa|cek)\\b");
    private static final Pattern P_MONEY_CONTEXT = Pattern.compile(
            "\\b(uang|duit|duitku|gaji|belanja|belanjaan|beli|kopi|ngopi|makan|makanan|minuman|transport|bensin|ojek"
                    + "|kategori|rekening|tabungan|dompet|hiburan|langganan|tagihan|listrik|pulsa|kuota|keuangan|kas"
                    + "|ewallet|e-wallet|gopay|ovo|linkaja)\\b");
    private static final String TRANSFER_VERBS =
            "transfer(?:in|kan)?|kirim(?:in|kan)?|ngirim(?:in)?|tf(?:in|kan)?|trf(?:in)?"
                    + "|pindah(?:in|kan)\\s+(?:duit|uang|dana|saldo)";
    private static final Pattern P_TX_VERB = Pattern.compile("\\b(" + TRANSFER_VERBS + "|isi|topup|top-up|bayar)\\b");
    // "bayar" is deliberately not here: "bayar utang ke hendra 400k" is a transfer, and "bayar" + an
    // e-wallet name is still caught by P_EWALLET_NAME.
    private static final Pattern P_TOPUP_VERB = Pattern.compile("\\b(isi|topup|top-up|top up)\\b");
    private static final Pattern P_EWALLET_NAME = Pattern.compile("\\b(go\\s?pay|ovo|link\\s?aja|ewallet|e-wallet)\\b");
    private static final Pattern P_TRANSFER = Pattern.compile("\\b(" + TRANSFER_VERBS + ")\\b");

    private static final String ME = "(?:aku|saya|gue|gua|gw)";
    private static final String SEND = "(?:transfer(?:in|kan)?|kirim(?:in|kan)?|ngirim(?:in)?|tf(?:in|kan)?|trf(?:in)?)";
    private static final Pattern P_HISTORY_NOUN = Pattern.compile("\\b(?:riwayat|mutasi|histor[iy]|rekap)\\b");
    /** Asks about money that already moved, although it contains a transfer or top-up verb. */
    private static final Pattern P_HISTORY_QUESTION = Pattern.compile(
            "\\b(?:kapan\\b.*\\b(?:terakhir|pernah)|terakhir\\s+kali|kali\\s+terakhir|last\\s+transfer"
                    + "|(?:berapa|brapa)\\s+(?:kali|total)|total\\b.*\\bberapa|how\\s+many\\s+times"
                    + "|(?<!belum )pernah\\s+(?:gak|ga|nggak|ngga|" + ME + "|" + SEND + ")"
                    + "|(?:transfer(?:an)?|uang|duit|dana)\\s+(?:yang\\s+)?(?:masuk|keluar)|transfer(?:an)?\\s+dari\\b.*\\bmasuk|incoming"
                    + "|siapa\\s+(?:(?:aja|saja)\\s+)?yang\\s+(?:\\w+\\s+)?" + SEND
                    + "|" + SEND + "\\s+ke\\s+siapa\\s+(?:aja|saja))\\b");
    /** "biaya transfer berapa total" asks about the feature; "transfer lagi seperti terakhir kali" is a command. */
    private static final Pattern P_NOT_HISTORY = Pattern.compile("\\b(?:biaya\\w*|admin|fee|limit\\w*|maksimal|cara\\w*"
            + "|(?:seperti|kayak|kaya)\\s+(?:yang\\s+)?terakhir)\\b");
    private static final Pattern P_LEDGER_TRACE = Pattern.compile(
            "\\b(?:(?:ke|ter|di)?potong(?:an)?|(?:ke|ter|di|auto)?deb[ie]t|transaksi|mutasi|tagihan|transferan|masuk|keluar|ditarik)\\b");
    private static final Pattern P_WHICH_ONE = Pattern.compile(
            "\\b(?:apaan|apa\\s+(?:ya|yah|sih|itu|tuh|nih|ini)|(?:itu|ini|tuh)\\s+apa|(?:buat|untuk|dari|transaksi)\\s+(?:apa|siapa|mana)"
                    + "|(?:ga|gak|gk|nggak|ngga|tidak|tak)\\s+(?:(?:aku|saya)\\s+)?(?:ngerasa|merasa|kenal\\w*|tau|tahu))\\b");
    private static final Pattern P_AMOUNT_RANGE = Pattern.compile(
            "\\b(?:di\\s?atas|di\\s?bawah|lebih|kurang|minimal|maksimal|antara|sampai|apa\\s+(?:aja|saja))\\b");
    private static final Pattern P_ONE_PAYEE_COMMAND = Pattern.compile("^\\W*(?:tolong\\s+|mau\\s+)?" + SEND + "\\b");
    private static final Pattern YEAR_NUMBER = Pattern.compile("\\b20\\d{2}\\b");
    private static final Pattern LAST_TIME_QUESTION = Pattern.compile(
            "(?i)\\b(?:kapan\\b.*\\b(?:terakhir|pernah)|terakhir\\s+kali|kali\\s+terakhir|last\\s+transfer|siapa\\b.*\\bterakhir)\\b");
    private static final Pattern EVER_QUESTION = Pattern.compile("\\bpernah\\b");
    private static final Pattern INCOMING_TRANSFER = Pattern.compile(
            "\\b(?:transfer(?:an)?|kiriman)\\b(?:\\s+\\w+){0,6}\\s+masuk\\b|\\bincoming\\s+transfer"
                    + "|\\b" + SEND + "\\s+(?:(?:uang|duit|dana)\\s+)?ke\\s+(?:rekeningku|(?:rekening\\s+)?" + ME + ")\\b");
    private static final Pattern OUTGOING_TRANSFER = Pattern.compile("\\b(?:" + SEND + "|uang keluar)\\b");
    /** The first name after "ke"/"dari", skipping "rekening" and titles; ledger rows carry the holder's name. */
    private static final Pattern COUNTERPARTY = Pattern.compile(
            "\\b(ke|dari)\\s+(?:(?:rekening|rek|pak|bapak|bu|mas|mbak|mba|kak|bang|om|tante|si)\\s+)*(\\p{L}{3,})\\b");
    /**
     * Words after "ke"/"dari" that are not a holder name: periods, pronouns, places, and family words. A family
     * word is a contact alias, so searching the ledger for "mama" would wrongly report zero.
     */
    private static final Set<String> NOT_A_COUNTERPARTY = Set.of(
            "aku", "saya", "gue", "gua", "rekening", "rekeningku", "siapa", "orang", "mana", "sini", "sana", "luar",
            "semua", "bank", "awal", "akhir", "bulan", "minggu", "tahun", "hari", "tanggal", "kemarin", "kemaren",
            "ibu", "bapak", "ayah", "mama", "mamah", "papa", "papah", "bunda", "umi", "abi", "adik", "adek", "kakak",
            "kakek", "nenek", "anak", "istri", "suami", "pacar", "keluarga", "ortu", "teman", "temen", "tante",
            "gopay", "ovo", "dana", "linkaja", "shopeepay", "ewallet", "wallet", "wondr", "tabungan", "yang", "ada"
    );

    /**
     * Intent keywords eligible for typo correction. Deliberately excludes amount words
     * ("juta", "ribu"), month names, and short tokens, so a name like "Juna" is never turned
     * into an amount and "tf"/"isi" are never guessed.
     */
    private static final Set<String> TYPO_LEXICON = Set.of(
            "transfer", "transferin", "transferkan", "kirim", "kirimin", "kirimkan",
            "topup", "gopay", "linkaja", "ewallet", "bayar",
            "mutasi", "pengeluaran", "pemasukan", "riwayat", "transaksi", "berapa",
            "quest", "tantangan", "progres", "lencana", "voucher", "reward", "hadiah",
            "bengkak", "boros", "lonjakan", "melonjak", "anomali", "kebocoran",
            "patungan", "jadwalkan", "ingatkan"
    );
    private static final Pattern WORD = Pattern.compile("\\p{L}+");
    private static final Pattern ELONGATED_LETTERS = Pattern.compile("([\\p{L}])\\1{2,}");
    private static final Pattern ANY_REPEATED_LETTERS = Pattern.compile("([\\p{L}])\\1+");
    /** Safe, unambiguous Indonesian chat shorthand expanded outside recipient slots. */
    private static final Map<String, String> CHAT_ABBREVIATIONS = Map.ofEntries(
            Map.entry("brp", "berapa"),
            Map.entry("bln", "bulan"),
            Map.entry("mgg", "minggu"),
            Map.entry("gmn", "gimana"),
            Map.entry("bgt", "banget"),
            Map.entry("blm", "belum"),
            Map.entry("udh", "udah"),
            Map.entry("sdh", "sudah"),
            Map.entry("skrg", "sekarang"),
            Map.entry("kmrn", "kemarin"),
            Map.entry("tgl", "tanggal"),
            Map.entry("utk", "untuk"),
            Map.entry("bwt", "buat"),
            Map.entry("yg", "yang"),
            Map.entry("dr", "dari"),
            Map.entry("td", "tadi"),
            Map.entry("klo", "kalau"),
            Map.entry("byr", "bayar"),
            Map.entry("brpa", "berapa"),
            Map.entry("brapa", "berapa")
    );
    private static final Set<String> KNOWN_WORDS = loadKnownWords();

    /**
     * Whole words of the IndoBERT vocabulary (nlp-training/export_known_words.py). A token found here is a
     * real word and is never "corrected": "tabungan" must not become "patungan", "beberapa" must not
     * become "berapa". Missing resource only disables this guard, it never breaks parsing.
     */
    private static Set<String> loadKnownWords() {
        try (var in = Tier0IndonesianParser.class.getResourceAsStream("/nlu/known-words.txt")) {
            if (in == null) {
                return Set.of();
            }
            Set<String> words = new java.util.HashSet<>();
            for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\\R")) {
                if (!line.isBlank()) {
                    words.add(line.trim());
                }
            }
            return Set.copyOf(words);
        } catch (java.io.IOException ex) {
            return Set.of();
        }
    }
    private static final int MIN_TYPO_TOKEN_LENGTH = 4;
    private static final int LONG_TOKEN_LENGTH_THRESHOLD = 9;
    private static final int DEFAULT_MAX_EDIT_DISTANCE = 1;
    private static final int LONG_TOKEN_MAX_EDIT_DISTANCE = 2;

    private static final Pattern RECIPIENT_MARKER = Pattern.compile("(?:ke|buat|untuk|kepada)");

    public Tier0Result parse(String message) {
        if (message == null || message.isBlank()) {
            return new Tier0Result(ParsedAction.UNKNOWN, null, null, null, null, null);
        }
        String trimmed = message.trim();
        // Keyword typos are corrected for intent detection and keyword-driven slots only. Amount and
        // recipient extraction keep the user's original text so names are never "corrected".
        String normalized = normalizeTypos(trimmed);
        return slotsFor(detectAction(normalized), trimmed);
    }

    /**
     * Slots (amount, recipient, e-wallet, mutation criteria) as they would be read if {@code action} is
     * the intent. Lets the router re-read a message after the model changed the intent: the amount is
     * independent of the intent, the rest is extracted for the new one.
     */
    public Tier0Result slotsFor(ParsedAction action, String message) {
        String trimmed = message.trim();
        String normalized = normalizeTypos(trimmed);
        Long amount = parseIndonesianAmount(trimmed);
        String recipient = action == ParsedAction.TRANSFER ? extractRecipientQuery(trimmed) : null;
        String provider = action == ParsedAction.TOPUP_EWALLET ? extractEwalletProvider(normalized) : null;
        String hint = action == ParsedAction.TOPUP_EWALLET ? extractEwalletHint(normalized) : null;
        ParsedMutationCriteria mut = action == ParsedAction.MUTATION_QUERY ? parseMutationCriteria(normalized) : null;
        return new Tier0Result(action, amount, recipient, provider, hint, mut);
    }

    /**
     * Replaces near-miss intent keywords ("trasnfer", "kirm", "gopya", "mutsi") with their canonical
     * form. A token is corrected only when it is >= 4 letters, is not a lexicon word, is not a known
     * Indonesian word ({@link #KNOWN_WORDS}), is not in the recipient slot (right after
     * ke/buat/untuk/kepada), shares its first letter with the keyword, and exactly one keyword lies
     * within 1 edit (2 edits for tokens of 9+ letters). Output is lowercase.
     */
    public String normalizeTypos(String message) {
        if (message == null || message.isBlank()) {
            return message;
        }
        String lowercaseMessage = message.toLowerCase(Locale.ROOT);
        Matcher wordMatcher = WORD.matcher(lowercaseMessage);
        StringBuilder normalizedMessageBuilder = new StringBuilder(lowercaseMessage.length());
        String previousWord = null;

        while (wordMatcher.find()) {
            String currentWord = wordMatcher.group();
            String correctedWord = resolveTypoCorrection(currentWord, previousWord);
            wordMatcher.appendReplacement(normalizedMessageBuilder, Matcher.quoteReplacement(correctedWord));
            previousWord = currentWord;
        }
        wordMatcher.appendTail(normalizedMessageBuilder);
        return normalizedMessageBuilder.toString();
    }

    private String resolveTypoCorrection(String currentWord, String previousWord) {
        boolean isRecipientPosition = previousWord != null && RECIPIENT_MARKER.matcher(previousWord).matches();
        if (isRecipientPosition) {
            return currentWord;
        }
        String collapsed = collapseElongation(currentWord);
        String expanded = CHAT_ABBREVIATIONS.getOrDefault(collapsed, collapsed);
        if (!expanded.equals(currentWord) && (TYPO_LEXICON.contains(expanded) || KNOWN_WORDS.contains(expanded) || CHAT_ABBREVIATIONS.containsKey(collapsed))) {
            return expanded;
        }
        String candidate = expanded;
        if (!isEligibleForTypoCorrection(candidate, previousWord)) {
            return candidate;
        }
        int maxEditDistance = resolveMaxEditDistance(candidate);
        return FuzzyMatchUtil.closestUnique(candidate, TYPO_LEXICON, maxEditDistance)
                .filter(candidateKeyword -> candidateKeyword.charAt(0) == candidate.charAt(0))
                .orElse(candidate);
    }

    /** Collapses 3+ repeated letters only when the collapsed form is a real/lexicon word (leaves gibberish like "pppppppp" untouched). */
    static String collapseElongation(String word) {
        if (word == null || word.length() < 3 || !ELONGATED_LETTERS.matcher(word).find()) {
            return word;
        }
        String single = ELONGATED_LETTERS.matcher(word).replaceAll("$1");
        if (single.length() >= 2 && (TYPO_LEXICON.contains(single) || KNOWN_WORDS.contains(single) || CHAT_ABBREVIATIONS.containsKey(single))) {
            return single;
        }
        String doubled = ELONGATED_LETTERS.matcher(word).replaceAll("$1$1");
        if (doubled.length() >= 2 && (TYPO_LEXICON.contains(doubled) || KNOWN_WORDS.contains(doubled))) {
            return doubled;
        }
        String squeezed = ANY_REPEATED_LETTERS.matcher(word).replaceAll("$1");
        if (squeezed.length() >= 2 && TYPO_LEXICON.contains(squeezed)) {
            return squeezed;
        }
        return word;
    }

    private boolean isEligibleForTypoCorrection(String currentWord, String previousWord) {
        boolean isRecipientPosition = previousWord != null && RECIPIENT_MARKER.matcher(previousWord).matches();
        return !isRecipientPosition
                && currentWord.length() >= MIN_TYPO_TOKEN_LENGTH
                && !TYPO_LEXICON.contains(currentWord)
                && !KNOWN_WORDS.contains(currentWord);
    }

    private int resolveMaxEditDistance(String word) {
        return word.length() >= LONG_TOKEN_LENGTH_THRESHOLD
                ? LONG_TOKEN_MAX_EDIT_DISTANCE
                : DEFAULT_MAX_EDIT_DISTANCE;
    }

    public ParsedAction detectAction(String message) {
        String lower = message.toLowerCase();
        if (P_QUEST.matcher(lower).find()) return ParsedAction.QUEST_PROGRESS;
        if (asksAboutOneTransaction(lower)) return ParsedAction.MUTATION_QUERY;
        boolean sharedCost = P_SPLIT.matcher(lower).find();
        if (sharedCost && !paysOnePerson(lower)) return ParsedAction.SPLIT_BILL;
        if (P_RECUR.matcher(lower).find()) return ParsedAction.RECURRING;
        if (P_ANOMALY.matcher(lower).find()) return ParsedAction.SPENDING_ANOMALY;
        if (isHistoryQuestion(lower)) return ParsedAction.MUTATION_QUERY;
        if (sharedCost) return ParsedAction.TRANSFER;
        boolean mutationSignal = P_MUTATION_STRONG.matcher(lower).find()
                || (P_MUTATION_WEAK.matcher(lower).find() && P_MONEY_CONTEXT.matcher(lower).find());
        if (mutationSignal && !P_TX_VERB.matcher(lower).find()) {
            return ParsedAction.MUTATION_QUERY;
        }
        if (P_TOPUP_VERB.matcher(lower).find() || P_EWALLET_NAME.matcher(lower).find()) {
            return ParsedAction.TOPUP_EWALLET;
        }
        if (P_TRANSFER.matcher(lower).find()) return ParsedAction.TRANSFER;
        return ParsedAction.UNKNOWN;
    }

    private boolean paysOnePerson(String lower) {
        return P_ONE_PAYEE.matcher(lower).find() && !P_SPLIT_GROUP.matcher(lower).find()
                && (P_TRANSFER.matcher(lower).find() || !readAmounts(lower).equals(NO_AMOUNT));
    }

    /** An amount means a command ("kirim ke siti 50rb, dia pernah transfer aku"), unless a history noun is there. */
    private boolean isHistoryQuestion(String lower) {
        boolean namesTransaction = P_TX_VERB.matcher(lower).find() || P_TOPUP_VERB.matcher(lower).find();
        if (!namesTransaction || P_NOT_HISTORY.matcher(lower).find()) {
            return false;
        }
        return P_HISTORY_NOUN.matcher(lower).find() || (P_HISTORY_QUESTION.matcher(lower).find()
                && readAmounts(YEAR_NUMBER.matcher(lower).replaceAll(" ")).equals(NO_AMOUNT));
    }

    /** "potongan 14.900 ini apa", "yang masuk 400rb dari siapa": wants the transaction of that amount, not a total. */
    private boolean asksAboutOneTransaction(String lower) {
        return P_LEDGER_TRACE.matcher(lower).find() && P_WHICH_ONE.matcher(lower).find()
                && !P_AMOUNT_RANGE.matcher(lower).find() && !P_ONE_PAYEE_COMMAND.matcher(lower).find()
                && parseIndonesianAmount(lower) != null;
    }

    /** "kapan terakhir aku transfer ke andi", "siapa yang terakhir kirim uang ke aku": wants the newest transaction. */
    public static boolean isLastTimeQuestion(String message) {
        return message != null && LAST_TIME_QUESTION.matcher(message).find();
    }

    /**
     * Amount in rupiah from number words ("dua ratus lima puluh ribu", "gopek"), digit+unit ("500rb",
     * "1,5 jt") or plain digits ("Rp 250.000"), checked in that order. Returns null when there is no
     * amount, or when the words name two different amounts (the caller then asks the user).
     */
    /**
     * The single rupiah amount in {@code text}, or null when there is none or several different ones
     * ("transfer ke andi 50rb terus isi gopay 20rb"). A revision names the old value and the new one:
     * "dari 200rb jadi 500rb", "gak jadi 200rb, 500rb aja" and "bukan 200rb tapi 300rb" all mean the
     * newer amount. See {@link #hasConflictingAmounts(String)}.
     */
    public Long parseIndonesianAmount(String text) {
        AmountReading r = readAmounts(text);
        return r.conflicting() ? null : r.amount();
    }

    /** True when the message names two or more different amounts that no revision phrase reconciles. */
    public boolean hasConflictingAmounts(String text) {
        return readAmounts(text).conflicting();
    }

    private record AmountHit(int start, long value) {
    }

    private record AmountReading(Long amount, boolean conflicting) {
    }

    private static final AmountReading NO_AMOUNT = new AmountReading(null, false);

    /**
     * "dari", "bukan", "gak jadi", "batal" right before an amount mark it as the value being replaced;
     * "sisa", "tinggal", "saldo" mark a balance mentioned as context ("saldo ovo cuma sisa seribu, isi 100rb").
     */
    private static final Pattern OLD_VALUE_MARKER = Pattern.compile(
            "(?:\\bdari|\\bbukan|\\b(?:gak|ga|gk|nggak|ngga|enggak|engga|tidak|tak)\\s+jadi|\\bbatal(?:in|kan)?|\\bsemula|\\btadinya|\\bawalnya|\\bsisa|\\btinggal|\\bsaldo(?:ku|nya)?)"
                    + "\\s*(?:rp\\.?\\s*)?$");
    /** "jadi", "jadinya", "ganti", "tapi" right before an amount mark it as the new value. */
    private static final Pattern NEW_VALUE_MARKER = Pattern.compile(
            "\\b(?:jadi|jadinya|jdi|ganti|diganti|ubah|diubah|tapi|tp)\\s*(?:ke\\s+)?(?:rp\\.?\\s*)?$");
    private static final Pattern NEGATED_JADI = Pattern.compile(
            "\\b(?:gak|ga|gk|nggak|ngga|enggak|engga|tidak|tak)\\s+(?:jadi|jdi)\\s*(?:rp\\.?\\s*)?$");

    private AmountReading readAmounts(String text) {
        if (text == null || text.isBlank()) {
            return new AmountReading(null, false);
        }
        String normalized = text.toLowerCase();
        List<AmountHit> hits = new java.util.ArrayList<>();
        boolean[] taken = new boolean[normalized.length()];

        Matcher um = UNIT_AMOUNT.matcher(normalized);
        int lastMillionEnd = -1;
        while (um.find()) {
            try {
                double base = Double.parseDouble(um.group(1).replace(',', '.'));
                String unit = um.group(2);
                boolean million = "jt".equals(unit) || "juta".equals(unit) || "jeti".equals(unit);
                long value = million ? Math.round(base * 1_000_000.0) : Math.round(base * 1_000.0);
                // "1jt 500rb" / "1 juta 500 ribu" is one amount (1.500.000), not two.
                boolean compoundTail = !million && value < 1_000_000 && lastMillionEnd >= 0
                        && normalized.substring(lastMillionEnd, um.start()).isBlank();
                if (compoundTail) {
                    AmountHit head = hits.removeLast();
                    hits.add(new AmountHit(head.start(), head.value() + value));
                } else if (value > 0) {
                    hits.add(new AmountHit(um.start(), value));
                }
                lastMillionEnd = million && value > 0 ? um.end() : -1;
                java.util.Arrays.fill(taken, um.start(), um.end(), true);
            } catch (NumberFormatException ignored) {
                // not an amount
            }
        }
        for (IndonesianNumberParser.Span sp : IndonesianNumberParser.findAmountSpans(normalized)) {
            if (sp.value() > 0 && !taken[sp.start()]) {
                hits.add(new AmountHit(sp.start(), sp.value()));
            }
        }
        if (hits.isEmpty()) {
            // Plain numbers only count when no "500rb" / word amount is present: "transfer ke 1234567890
            // 50rb" names an account number, not a second amount. Long runs (>= 10 digits) are account or
            // phone numbers whenever a shorter number is also present.
            List<AmountHit> plain = new java.util.ArrayList<>();
            List<AmountHit> longRuns = new java.util.ArrayList<>();
            Matcher pm = PLAIN_AMOUNT.matcher(normalized);
            while (pm.find()) {
                String raw = pm.group(1);
                try {
                    long parsed = Long.parseLong(raw.replace(".", ""));
                    if (parsed <= 0) {
                        continue;
                    }
                    AmountHit hit = new AmountHit(pm.start(), parsed);
                    if (!raw.contains(".") && raw.length() >= 10) {
                        longRuns.add(hit);
                    } else {
                        plain.add(hit);
                    }
                } catch (NumberFormatException ignored) {
                    // not an amount
                }
            }
            hits = plain.isEmpty() ? longRuns : plain;
        }
        if (hits.isEmpty()) {
            return new AmountReading(null, false);
        }
        hits.sort(java.util.Comparator.comparingInt(AmountHit::start));
        if (hits.stream().map(AmountHit::value).distinct().count() == 1) {
            return new AmountReading(hits.getFirst().value(), false);
        }

        // Several different amounts: keep the ones not marked as the replaced value; a "jadi X" wins.
        Long newest = null;
        List<AmountHit> kept = new java.util.ArrayList<>();
        for (AmountHit h : hits) {
            String before = normalized.substring(Math.max(0, h.start() - 25), h.start());
            if (NEW_VALUE_MARKER.matcher(before).find() && !NEGATED_JADI.matcher(before).find()) {
                newest = h.value();
            }
            if (!OLD_VALUE_MARKER.matcher(before).find()) {
                kept.add(h);
            }
        }
        if (newest != null) {
            return new AmountReading(newest, false);
        }
        if (!kept.isEmpty() && kept.size() < hits.size()
                && kept.stream().map(AmountHit::value).distinct().count() == 1) {
            return new AmountReading(kept.getFirst().value(), false);
        }
        return new AmountReading(null, true);
    }

    public static boolean isRepeatIntent(String message) {
        return message != null && !message.isBlank() && REPEAT_INTENT.matcher(message).find();
    }

    public String extractRecipientQuery(String message) {
        String cleaned = UNIT_AMOUNT.matcher(message).replaceAll(AMOUNT_MARK);
        cleaned = IndonesianNumberParser.replaceAmountPhrases(cleaned, AMOUNT_MARK);
        cleaned = PLAIN_AMOUNT.matcher(cleaned).replaceAll(AMOUNT_MARK);
        cleaned = FILLER_WORDS.matcher(cleaned).replaceAll(" ").trim();
        String recipient = findRecipient(cleaned);
        // "kirim 50rb siti": the name comes after the amount.
        return recipient != null ? recipient : findRecipient(cleaned.replace(AMOUNT_MARK.trim(), " "));
    }

    private static String findRecipient(String cleaned) {
        Matcher m = RECIPIENT_KE.matcher(cleaned);
        if (m.find()) {
            String candidate = TRAILING_PURPOSE.matcher(m.group(1).trim()).replaceFirst("").replaceAll("\\s+", " ");
            return candidate.length() >= 2 ? candidate : null;
        }
        m = RECIPIENT_AFTER_VERB.matcher(cleaned);
        if (m.find()) {
            String candidate = TRAILING_PURPOSE.matcher(m.group(1).trim()).replaceFirst("").replaceAll("\\s+", " ");
            String firstWord = candidate.split(" ")[0].toLowerCase(Locale.ROOT);
            return candidate.length() >= 2 && !NOT_A_NAME_AFTER_VERB.contains(firstWord) ? candidate : null;
        }
        return null;
    }

    public String extractEwalletProvider(String message) {
        String lower = message.toLowerCase();
        if (lower.matches("(?s).*\\bgo\\s?pay\\b.*")) return "GOPAY";
        if (lower.contains("ovo")) return "OVO";
        if (lower.matches("(?s).*\\blink\\s?aja\\b.*")) return "LINKAJA";
        return null;
    }

    public String extractEwalletHint(String message) {
        String lower = message.toLowerCase();
        if (lower.contains("biasa") || lower.contains("rutin")) return "biasa";
        if (lower.contains("utama")) return "utama";
        return null;
    }

    private static final Map<Integer, String> MONTH_NAMES_ID = Map.ofEntries(
            Map.entry(1, "Januari"), Map.entry(2, "Februari"), Map.entry(3, "Maret"),
            Map.entry(4, "April"), Map.entry(5, "Mei"), Map.entry(6, "Juni"),
            Map.entry(7, "Juli"), Map.entry(8, "Agustus"), Map.entry(9, "September"),
            Map.entry(10, "Oktober"), Map.entry(11, "November"), Map.entry(12, "Desember")
    );

    private static final Map<String, Integer> MONTH_KEYWORDS = Map.ofEntries(
            Map.entry("januari", 1), Map.entry("jan", 1),
            Map.entry("februari", 2), Map.entry("feb", 2),
            Map.entry("maret", 3), Map.entry("mar", 3),
            Map.entry("april", 4), Map.entry("apr", 4),
            Map.entry("mei", 5),
            Map.entry("juni", 6), Map.entry("jun", 6),
            Map.entry("juli", 7), Map.entry("jul", 7),
            Map.entry("agustus", 8), Map.entry("agu", 8), Map.entry("agt", 8),
            Map.entry("september", 9), Map.entry("sep", 9),
            Map.entry("oktober", 10), Map.entry("okt", 10),
            Map.entry("november", 11), Map.entry("nov", 11),
            Map.entry("desember", 12), Map.entry("des", 12)
    );

    public ParsedMutationCriteria parseMutationCriteria(String message) {
        return parseMutationCriteria(message, WibTimeUtil.nowWib());
    }

    /** Same as {@link #parseMutationCriteria(String)} with an explicit clock, for tests. */
    public ParsedMutationCriteria parseMutationCriteria(String message, OffsetDateTime nowWib) {
        String lower = message.toLowerCase();
        ParsedMutationCriteria base = monthCriteria(lower, YearMonth.from(nowWib));
        if (asksAboutOneTransaction(lower)) {
            // "kemarin" is often loose here, so look back three months and let the reply show the date.
            return new ParsedMutationCriteria(base.period(), "3 bulan terakhir", null,
                    base.isIncomeQuery() ? "Uang masuk" : "Uang keluar", null, base.isIncomeQuery(),
                    nowWib.minusMonths(3), null, parseIndonesianAmount(lower));
        }
        DateWindow window = dateWindow(lower, nowWib);
        if (window == null && (isLastTimeQuestion(lower) || EVER_QUESTION.matcher(lower).find())
                && !lower.matches(".*\\bbulan (ini|lalu|kemarin)\\b.*") && !mentionsMonth(lower)) {
            // Without a period, "this month" would wrongly answer "never".
            window = new DateWindow("12 bulan terakhir", nowWib.minusMonths(12), null);
        }
        if (window == null) {
            return base;
        }
        String period = YearMonth.from(window.start().atZoneSameInstant(WibTimeUtil.WIB_ZONE)).toString();
        return base.withRange(period, window.label(), window.start(), window.end());
    }

    /**
     * Short windows, checked before month names. Mirrors the transactions module presets: "hari ini" is
     * today from 00:00 WIB, "N hari terakhir" is now minus N days. Weeks start on Monday.
     */
    private static DateWindow dateWindow(String lower, OffsetDateTime now) {
        OffsetDateTime today = now.toLocalDate().atStartOfDay(WibTimeUtil.WIB_ZONE).toOffsetDateTime();
        OffsetDateTime monday = today.minusDays(now.getDayOfWeek().getValue() - 1L);
        DateWindow year = yearWindow(lower, now);
        if (year != null) {
            return year;
        }
        if (lower.matches(".*\\bhari ini\\b.*")) {
            return new DateWindow("hari ini", today, null);
        }
        if (lower.matches(".*\\bkemarin\\b.*") && !lower.matches(".*\\bbulan kemarin\\b.*")) {
            return new DateWindow("kemarin", today.minusDays(1), today);
        }
        if (lower.matches(".*\\b(minggu|pekan) (lalu|kemarin)\\b.*")) {
            return new DateWindow("minggu lalu", monday.minusWeeks(1), monday);
        }
        if (lower.matches(".*\\b(minggu|pekan) ini\\b.*")) {
            return new DateWindow("minggu ini", monday, null);
        }
        if (lower.matches(".*\\b(7|tujuh) hari\\b.*|.*\\bseminggu (terakhir|belakangan)\\b.*")) {
            return new DateWindow("7 hari terakhir", now.minusDays(7), null);
        }
        if (lower.matches(".*\\b(30|tiga puluh) hari\\b.*|.*\\bsebulan (terakhir|belakangan)\\b.*")) {
            return new DateWindow("30 hari terakhir", now.minusDays(30), null);
        }
        if (lower.matches(".*\\b(3|tiga) bulan (terakhir|belakangan)\\b.*")) {
            return new DateWindow("3 bulan terakhir", now.minusMonths(3), null);
        }
        return null;
    }

    private static final Pattern YEAR_PHRASE = Pattern.compile("\\btahun\\s+(ini|lalu|kemarin|kemaren|(\\d{4}))\\b");

    /** "tahun ini" = 1 Jan WIB until now; "tahun lalu" and "tahun 2025" = that whole calendar year. A month name wins. */
    private static DateWindow yearWindow(String lower, OffsetDateTime now) {
        Matcher m = YEAR_PHRASE.matcher(lower);
        if (!m.find() || mentionsMonth(lower)) {
            return null;
        }
        int currentYear = now.getYear();
        int year = m.group(2) != null ? Integer.parseInt(m.group(2))
                : "ini".equals(m.group(1)) ? currentYear : currentYear - 1;
        OffsetDateTime start = LocalDate.of(year, 1, 1).atStartOfDay(WibTimeUtil.WIB_ZONE).toOffsetDateTime();
        String label = "ini".equals(m.group(1)) ? "tahun ini (" + year + ")"
                : m.group(2) != null ? "tahun " + year : "tahun lalu (" + year + ")";
        return new DateWindow(label, start, year == currentYear ? null : start.plusYears(1));
    }

    private static boolean mentionsMonth(String lower) {
        for (String word : lower.split("[^\\p{L}]+")) {
            if (MONTH_KEYWORDS.containsKey(word)) {
                return true;
            }
        }
        return false;
    }

    private static final Pattern MONEY_THAT_CAME_IN = Pattern.compile(
            "\\b(?:yang|duit|dana)\\s+masuk\\b(?!\\s+(?:kategori|akal))");
    /**
     * Shops and bills searched by name in the ledger, so "total gofood" is never answered with all spending.
     * shortcut: a fixed list and one LIKE term per word; read the user's own merchant names when it grows.
     */
    private static final Pattern MERCHANT = Pattern.compile(
            "\\b(?:gofood|grabfood|shopeefood|gojek|grab|maxim|indomaret|alfamart|alfamidi|superindo|tokopedia|shopee|lazada"
                    + "|tiktok|netflix|spotify|youtube|disney|starbucks|listrik|pln|pulsa|kuota|pdam|indihome|wifi|bpjs)\\b");

    private ParsedMutationCriteria monthCriteria(String lower, YearMonth currentYm) {
        String period = currentYm.toString();
        String periodLabel = WibTimeUtil.formatMonthLabel(period) + " (bulan ini)";

        if (lower.matches(".*\\b(bulan lalu|bulan kemarin)\\b.*")) {
            YearMonth prev = currentYm.minusMonths(1);
            period = prev.toString();
            periodLabel = WibTimeUtil.formatMonthLabel(period) + " (bulan lalu)";
        } else {
            for (Map.Entry<String, Integer> entry : MONTH_KEYWORDS.entrySet()) {
                if (lower.matches(".*\\b" + entry.getKey() + "\\b.*")) {
                    int m = entry.getValue();
                    int year = (m > currentYm.getMonthValue()) ? currentYm.getYear() - 1 : currentYm.getYear();
                    YearMonth targetYm = YearMonth.of(year, m);
                    period = targetYm.toString();
                    periodLabel = MONTH_NAMES_ID.get(m) + " " + year;
                    break;
                }
            }
        }

        boolean isIncome = lower.matches(".*\\b(pemasukan|gaji|uang masuk|incoming)\\b.*")
                || (MONEY_THAT_CAME_IN.matcher(lower).find() && !lower.contains("keluar"));

        Matcher merchant = MERCHANT.matcher(lower);
        if (merchant.find()) {
            String name = merchant.group();
            return new ParsedMutationCriteria(period, periodLabel, null,
                    Character.toUpperCase(name.charAt(0)) + name.substring(1), name, isIncome);
        }

        if (lower.matches(".*\\b(tiket pesawat|pesawat|penerbangan)\\b.*")) {
            return new ParsedMutationCriteria(period, periodLabel, null, "Tiket Pesawat", "PESAWAT", false);
        }
        if (lower.matches(".*\\b(kopi|ngopi|makan|makanan|minuman|jajan|kuliner)\\b.*")) {
            String kw = lower.matches(".*\\b(kopi|ngopi)\\b.*") ? "KOPI" : null;
            return new ParsedMutationCriteria(period, periodLabel, "FOOD_BEVERAGE", "Makanan & minuman", kw, false);
        }
        if (lower.matches(".*\\b(transport|transportasi|ojek|kereta|commuter|bensin)\\b.*")) {
            return new ParsedMutationCriteria(period, periodLabel, "TRANSPORT", "Transportasi", null, false);
        }
        if (lower.matches(".*\\b(topup|top-up|top up|gopay|ovo|linkaja|ewallet|e-wallet)\\b.*")) {
            return new ParsedMutationCriteria(period, periodLabel, "TOPUP", "Top-up", null, false);
        }
        if (lower.matches(".*\\b(belanja|shopping|marketplace)\\b.*")) {
            return new ParsedMutationCriteria(period, periodLabel, "SHOPPING", "Belanja", null, false);
        }
        if (lower.matches(".*\\b(kesehatan|apotek|obat|dokter)\\b.*")) {
            return new ParsedMutationCriteria(period, periodLabel, "HEALTH", "Kesehatan", null, false);
        }
        boolean mentionsSalary = lower.matches(".*\\b(gaji|salary)\\b.*");
        boolean mentionsOutgoing = lower.contains("keluar");
        if (!mentionsSalary && !mentionsOutgoing && INCOMING_TRANSFER.matcher(lower).find()) {
            return transferCriteria(period, periodLabel, true, lower);
        }
        if (OUTGOING_TRANSFER.matcher(lower).find() && (!isIncome || mentionsOutgoing)) {
            return transferCriteria(period, periodLabel, false, lower);
        }
        if (lower.matches(".*\\bgaji\\b.*")) {
            return new ParsedMutationCriteria(period, periodLabel, "SALARY", "Gaji", null, true);
        }
        return new ParsedMutationCriteria(period, periodLabel, null, isIncome ? "Pemasukan" : "Semua Pengeluaran", null, isIncome);
    }

    /** Transfers in one direction, narrowed to the named person when there is one ("riwayat transfer ke siti"). */
    private static ParsedMutationCriteria transferCriteria(String period, String periodLabel,
                                                           boolean incoming, String lower) {
        String direction = incoming ? "dari" : "ke";
        String label = incoming ? "Uang masuk" : "Uang keluar";
        String keyword = null;
        Matcher m = COUNTERPARTY.matcher(lower);
        while (m.find()) {
            String name = m.group(2);
            if (m.group(1).equals(direction) && !NOT_A_COUNTERPARTY.contains(name) && !MONTH_KEYWORDS.containsKey(name)) {
                // The leading space matches whole first words only ("BNI · ANDI PRATAMA", not "SANDI").
                keyword = " " + name;
                label += " " + direction + " " + Character.toUpperCase(name.charAt(0)) + name.substring(1);
                break;
            }
        }
        return new ParsedMutationCriteria(period, periodLabel, incoming ? "INCOMING_TRANSFER" : "OUTGOING_TRANSFER",
                label, keyword, incoming);
    }
}
