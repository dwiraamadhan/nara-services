package id.bni.nara.module.assistant.parser;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recognises chat messages that look like banking commands but must not create a draft, or that are too
 * small to classify, so they are answered before Tier-0 and the NLU model run (docs/NLU_ASSISTANT.md,
 * "Edge case"). Pure text rules, no database: the caller decides what to do with the active draft.
 *
 * <ul>
 *   <li>{@link Kind#CANCEL}: "gak jadi transfer", "batalin", "jangan kirim dulu"</li>
 *   <li>{@link Kind#COMPLAINT}: "kemarin aku transfer ke andi 200rb kok belum masuk"</li>
 *   <li>{@link Kind#FUTURE_SCHEDULE}: "besok transfer ke andi 100rb" (scheduling is not supported)</li>
 *   <li>{@link Kind#MULTI_AMOUNT}: "transfer ke andi 50rb terus isi gopay 20rb"</li>
 *   <li>{@link Kind#NON_MONEY_OBJECT}: "kirim salam ke siti", "transfer energi" (the object is not money)</li>
 *   <li>Fixed replies, see {@link #FIXED_REPLY_RULES}: PIN typed in chat, judi online / pinjol, game top-up,
 *       asking for money instead of sending it, a negative amount, an unsaved account number, a mutation
 *       period that has not happened yet or spans a year</li>
 *   <li>{@link Kind#ACKNOWLEDGEMENT} / {@link Kind#GREETING}: "oke makasih", "halo nara"</li>
 * </ul>
 */
@Component
public class ConversationEdgeCases {

    public enum Kind {
        NONE, CANCEL, COMPLAINT, DOUBLE_CHARGE, UNRECOGNIZED_TRANSACTION, FUTURE_SCHEDULE, MULTI_AMOUNT, NON_MONEY_OBJECT, ACKNOWLEDGEMENT, GREETING,
        CONVERSATIONAL_REPAIR,
        PIN_SHARED, PIN_HELP, RISKY_FINANCE, GAME_TOPUP, MONEY_REQUEST, NEGATIVE_AMOUNT, UNSAVED_ACCOUNT_NUMBER, OWN_ACCOUNT_TRANSFER,
        FUTURE_PERIOD
    }

    private record Rule(Kind kind, Pattern pattern) {
    }

    private static final String VERB = "(?:transfer|kirim|ngirim|tf|trf|isi|top\\s*-?up)\\w*";
    private static final String MUTATION = "(?:mutasi|riwayat|transaksi|pengeluaran\\w*|pemasukan\\w*|histori|history)";

    /**
     * Messages that get a fixed reply and never a draft, matched on the raw lowercase text (the typo
     * normaliser could turn "togel" into a known word) before every other rule. First match wins, so the
     * PIN warning beats everything else in the same message.
     */
    private static final List<Rule> FIXED_REPLY_RULES = List.of(
            new Rule(Kind.PIN_SHARED, Pattern.compile("\\bpin(?:ku|nya)?\\b\\D{0,15}\\b\\d{4,8}\\b")),
            new Rule(Kind.PIN_HELP, Pattern.compile(
                    "\\b(?:ganti|ubah|reset|lupa|buka\\s+blokir)\\s+pin\\b|\\bpin(?:ku|nya)?\\s+(?:ke|ter)?(?:blokir|kunci|kekunci)\\b")),
            new Rule(Kind.RISKY_FINANCE, Pattern.compile(
                    "\\b(?:judi|judol|togel|kasino|casino|taruhan|betting|slot\\s*(?:gacor|online|\\d+)|deposit\\s+slot"
                            + "|bandar\\s+(?:togel|judi|bola)|pinjol|pinjaman\\s+online)\\b")),
            new Rule(Kind.GAME_TOPUP, Pattern.compile(
                    "\\b(?:top\\s*-?up|isi|beli)\\s+(?:game|ml|mlbb|ff|free\\s*fire|pubg|genshin|valorant|roblox)\\b"
                            + "|\\b(?:beli\\s+)?diamond\\s+(?:ml|mlbb|ff)\\b|\\bbeli\\s+diamond\\b")),
            new Rule(Kind.MONEY_REQUEST, Pattern.compile(
                    "\\bminta\\s+(?:uang|duit|dana|kiriman|transferan)\\b|\\bminta\\s+(?:transfer|tf|kirim)\\w*\\s+dari\\b"
                            + "|\\btagih(?:in|kan)?\\b|\\bpinj[ae]m\\w*\\s+(?:uang|duit)\\s+(?:ke|dari)\\s+\\p{L}(?!.*\\b(?:balikin|kembalikan|bayarin|lunasin|gantiin|transfer|kirim|tf)\\b)"
                            + "|\\b(?:transfer|kirim|tf)\\w*\\s+dari\\s+\\p{L}+(?:\\s+\\p{L}+)?\\s+ke\\s+(?:rekening\\s+)?(?:aku|saya|gue|gw|ku)\\b")),
            new Rule(Kind.NEGATIVE_AMOUNT, Pattern.compile("\\b" + VERB + "\\b.*(?:^|[\\s(])(?:-|minus\\s+)\\s*\\d")),
            new Rule(Kind.UNSAVED_ACCOUNT_NUMBER, Pattern.compile(
                    "\\b(?:transfer|kirim|ngirim|tf|trf)\\w*\\b.*\\bke\\s+(?:no(?:mor)?\\.?\\s+)?(?:rek(?:ening)?\\.?\\s+|hp\\s+)?\\d{6,}\\b")),
            new Rule(Kind.OWN_ACCOUNT_TRANSFER, Pattern.compile(
                    "\\b(?:transfer|kirim|tf|trf|pindah)\\w*\\b.*\\bke\\s+(?:rekening|rek|tabungan|akun)"
                            + "(?:ku\\b|\\s+(?:sendiri|saya|aku|gue|gw|pribadi)\\b)")),
            new Rule(Kind.FUTURE_PERIOD, Pattern.compile(
                    "\\b" + MUTATION + "\\b.*\\b(?:(?:bulan|minggu|pekan|tahun)\\s+depan|besok|lusa)\\b"))
    );

    private static final Pattern TX_VERB = Pattern.compile(
            "\\b(transfer(?:in|kan)?|kirim(?:in|kan)?|tf|trf|isi|topup|top-up|top up|bayar(?:in)?)\\b");

    // "jangan lupa transfer" is a reminder, not a cancellation.
    private static final Pattern CANCEL = Pattern.compile(
            "\\b(?:(?:gak|ga|gk|nggak|ngga|enggak|engga|tidak|tak|ndak)\\s+jadi"
                    + "|(?:di)?batal(?:in|kan)?|cancel|urungkan"
                    + "|hapus\\s+draf(?:t|nya)?"
                    + "|jangan\\s+(?!lupa\\b|sampai\\b|sampe\\b)(?:\\w+\\s+){0,2}?(?:di)?(?:transfer|kirim|tf|isi|topup))\\b");

    /** After a cancel phrase, "500rb aja", "ke budi aja", "tapi ...", "jadinya ..." turn it into a correction. */
    private static final Pattern CORRECTION_AFTER = Pattern.compile(
            "\\b(?:tapi|tp|jadinya|diganti|ganti)\\b"
                    + "|(?:\\d+(?:[.,]\\d+)*\\s*(?:rb|rbu|ribu|rebu|k|jt|jeti|juta)?|\\bke\\s+\\p{L}+)\\s+(?:aja|saja)\\b");

    /** Problems with a transfer that already happened: never a reason to prepare a new draft. */
    private static final Pattern COMPLAINT = Pattern.compile(
            "\\bkok\\s+(?:belum|blm|gak|ga|nggak|tidak)\\s+(?:masuk|sampai|sampe|nyampe|diterima|terkirim)\\b"
                    + "|\\b(?:belum|blm)\\s+(?:masuk|sampai|sampe|nyampe|diterima|terkirim)\\b"
                    + "|\\b(?:transfer|kirim|tf|uang|duit|dana)\\w*\\s+(?:\\w+\\s+){0,2}?(?:ga|gak|gk|nggak|ngga|tidak|tak)\\s+(?:sampai|sampe|nyampe|diterima|terkirim)\\b"
                    + "|\\b(?:salah|keliru)\\s+(?:transfer|kirim|tf|rekening|nominal|orang)\\b"
                    + "|\\b(?:transfer|kirim|tf|topup|top\\s+up|top-up|transaksi)\\w*\\s+(?:\\w+\\s+){0,3}?(?:gagal|nyangkut|tertahan|pending)\\b"
                    + "|\\b(?:gagal|nyangkut|tertahan)\\s+(?:\\w+\\s+){0,2}?(?:transfer|kirim|tf|topup|transaksi)\\b"
                    + "|\\b(?:refund(?!.*\\b(?:tercatat|sudah\\s+masuk|udah\\s+masuk)\\b)|komplain|keluhan|balikin\\s+uang|kembalikan\\s+uang|(?:uang|duit)(?:ku|nya)?\\s+(?:aku\\s+|saya\\s+)?(?:hilang|raib|ilang|lenyap))\\b");
    private static final String CHARGED = "(?:(?:ke|ter|di)(?:deb[ie]t|potong|tagih)|(?:ke)?charge|deb[ie]t)";
    /** "kedebit 2x di minimarket"; "naik dua kali lipat" and the question "ada yang kepotong ganda gak" are spending checks. */
    private static final Pattern DOUBLE_CHARGE = Pattern.compile(
            "\\b" + CHARGED + "\\b(?:\\s+\\w+){0,3}?\\s+(?:(?:2|dua)\\s*(?:x|kali)|dobel|double|ganda)\\b(?!\\s+(?:lipat|ga|gak|nggak|ngga))"
                    + "|\\b(?:dobel|double)\\s+" + CHARGED + "\\b");
    private static final Pattern UNRECOGNIZED_TRANSACTION = Pattern.compile(
            "\\b(?:transaksi|deb[ie]t|potongan|tagihan)\\b.*\\b(?:ga|gak|gk|nggak|ngga|tidak|tak|bukan)\\s+(?:pernah\\s+)?"
                    + "(?:(?:aku|saya|gue|gw)\\s+)?(?:kenal\\w*|ngerasa|merasa|lakukan|(?:nge)?lakuin|yang\\s+lakuin)\\b");
    /** "tadi aku transfer ke andi 200rb": reporting a past transfer, unless it is a question about history. */
    private static final Pattern PAST_TRANSFER = Pattern.compile(
            "\\b(?:udah|sudah|sdh|tadi|kemarin|kemaren|barusan)\\s+(?:aku\\s+|saya\\s+|gw\\s+|gue\\s+|ku\\s+)?(?:transfer|kirim|tf|isi|topup)");
    private static final Pattern HISTORY_QUESTION = Pattern.compile(
            "\\b(?:berapa|siapa|kapan|apa\\s+aja|apa\\s+saja|total|riwayat|mutasi|histori|history|cek)\\b|\\?");

    private static final Pattern FUTURE = Pattern.compile(
            "\\b(?:besok|besuk|(?<!kemarin\\s)(?<!kemaren\\s)lusa|nanti\\s+(?:pagi|siang|sore|malam|malem)|tanggal\\s+\\d{1,2}|tgl\\s+\\d{1,2}|jam\\s+\\d{1,2})\\b");
    private static final Pattern PAST_TIME = Pattern.compile("\\b(?:kemarin|kemaren|tadi|barusan)\\b");
    private static final Pattern NOW = Pattern.compile("\\b(sekarang|skrg|langsung|saat\\s+ini)\\b");
    /** "transfer ke andi 50rb buat makan besok": the time word belongs to the purpose, not the transfer. */
    private static final Pattern PURPOSE = Pattern.compile("\\b(buat|untuk|utk|bwt|keperluan)\\b");

    /**
     * A transfer verb whose object is plainly not money. Words that are also common given names (cinta, bunga,
     * cahaya) stay out: only the contact list can tell those apart (AssistantTransferService).
     */
    private static final Pattern NON_MONEY_OBJECT = Pattern.compile(
            "\\b(?:transfer(?:in|kan)?|kirim(?:in|kan)?|ngirim(?:in)?|tf(?:in|kan)?|trf)\\s+(?:(?:dong|aja|ya|deh)\\s+)?"
                    + "(salam|pesan|chat|doa|kabar|foto|video|file|dokumen|data|lokasi|email|link|stiker|lagu|undangan"
                    + "|energi|ilmu|pemain)(?:nya|ku)?\\b");

    private static final Pattern MUTATION_WORDS = Pattern.compile(
            "\\b(riwayat|mutasi|transaksi|pengeluaran\\w*|pemasukan\\w*|habis\\s+berapa|histori|history)\\b");

    private static final Set<String> ACK_WORDS = Set.of(
            "ok", "oke", "okay", "okey", "oki", "sip", "siap", "mantap", "mantul", "makasih", "makasi", "terima", "kasih",
            "trims", "tq", "thanks", "thank", "thx", "you", "ya", "iya", "yaa", "yup", "noted", "baik", "hmm", "hm",
            "wkwk", "wkwkwk", "haha", "hehe", "good", "nice", "keren", "gokil", "mantab", "cakep", "wow", "asik", "asyik");
    /** "kamu siapa", "nara itu apa", "who are you": answered with the greeting, which introduces NARA. */
    private static final Pattern IDENTITY_QUESTION = Pattern.compile(
            "^\\W*(?:(?:kamu|km|kau|lu|lo|nara)\\s+(?:itu\\s+|tuh\\s+)?(?:siapa|apa(?:an)?)|siapa\\s+(?:kamu|km|kau|lu|lo|nara)"
                    + "|who\\s+are\\s+you|what\\s+are\\s+you)\\W*(?:sih|ya|nara|kak|deh)?\\W*$");
    /** Friendly repair when the user reacts to a confusing or off-target reply ("kok gituu", "kenapa kok ngaco"). */
    private static final Pattern CONVERSATIONAL_REPAIR = Pattern.compile(
            "^\\W*(?:(?:kenapa\\s+)?kok\\s+(?:gitu+\\w*|ngaco+\\w*|salah(?:\\s+terus)?|aneh\\w*)"
                    + "|(?:kenapa|knp)\\s+(?:ngaco+\\w*|salah(?:\\s+terus)?|ga+k?\\s+nyambung)"
                    + "|ngaco+\\w*(?:\\s+(?:nih|deh|banget|bgt|sih))?"
                    + "|(?:ga+k?|nggak|tidak)\\s+nyambung(?:\\s+(?:nih|deh|sih|banget))?"
                    + "|iya+\\s+(?:coba\\s+)?gimana\\w*"
                    + "|bukan\\s+(?:itu|gitu)(?:\\s+maksud\\w*)?"
                    + "|salah\\s+paham(?:\\s+(?:nih|deh|kamu|nara))?"
                    + "|(?:hah\\s+)?(?:maksud(?:nya|ku)\\s+)?gimana\\s+(?:sih|dong|ya|nih)"
                    + "|(?:aku\\s+|saya\\s+)?(?:gak|ga|gk|nggak|tidak)\\s+(?:paham|ngerti|jelas)\\w*"
                    + "|bingung(?:\\s+(?:nih|deh|banget|sih))?)\\W*$",
            Pattern.CASE_INSENSITIVE);
    private static final Set<String> GREETING_WORDS = Set.of(
            "halo", "hallo", "hai", "hi", "hello", "hey", "pagi", "siang", "sore", "malam", "selamat",
            "assalamualaikum", "permisi", "kabar");
    private static final Set<String> SOFT_WORDS = Set.of(
            "nara", "kak", "deh", "dong", "ya", "nih", "sih", "aja", "banget", "bgt", "ka", "min", "lagi",
            "banyak", "bantuannya", "infonya", "apa", "gimana");

    private final Tier0IndonesianParser parser;

    public ConversationEdgeCases(Tier0IndonesianParser parser) {
        this.parser = parser;
    }

    public Kind classify(String message) {
        if (message == null || message.isBlank()) {
            return Kind.NONE;
        }
        String raw = message.toLowerCase().trim();
        for (Rule rule : FIXED_REPLY_RULES) {
            if (rule.pattern().matcher(raw).find()) {
                return rule.kind();
            }
        }
        String lower = parser.normalizeTypos(raw);
        boolean txVerb = TX_VERB.matcher(lower).find();

        Matcher cancel = CANCEL.matcher(lower);
        if (cancel.find() && !CORRECTION_AFTER.matcher(lower.substring(cancel.end())).find()) {
            return Kind.CANCEL;
        }
        if (COMPLAINT.matcher(lower).find()
                || (PAST_TRANSFER.matcher(lower).find() && !HISTORY_QUESTION.matcher(lower).find())) {
            return Kind.COMPLAINT;
        }
        if (DOUBLE_CHARGE.matcher(lower).find()) {
            return Kind.DOUBLE_CHARGE;
        }
        // With an amount the ledger can be searched instead (Tier0IndonesianParser).
        if (UNRECOGNIZED_TRANSACTION.matcher(lower).find() && parser.parseIndonesianAmount(lower) == null) {
            return Kind.UNRECOGNIZED_TRANSACTION;
        }
        if (nonMoneyObjectIn(lower).isPresent()) {
            return Kind.NON_MONEY_OBJECT;
        }
        if (txVerb && isScheduled(lower)) {
            return Kind.FUTURE_SCHEDULE;
        }
        if (txVerb && !MUTATION_WORDS.matcher(lower).find() && parser.hasConflictingAmounts(lower)) {
            return Kind.MULTI_AMOUNT;
        }
        if (IDENTITY_QUESTION.matcher(lower).find()) {
            return Kind.GREETING;
        }
        if (CONVERSATIONAL_REPAIR.matcher(lower).find()) {
            return Kind.CONVERSATIONAL_REPAIR;
        }
        return smallTalk(lower);
    }

    /** The non-money object of "kirim salam ke siti" ("salam"), unless the message also names an amount. */
    public Optional<String> nonMoneyObject(String message) {
        if (message == null || message.isBlank()) {
            return Optional.empty();
        }
        return nonMoneyObjectIn(parser.normalizeTypos(message.toLowerCase().trim()));
    }

    private Optional<String> nonMoneyObjectIn(String lower) {
        Matcher m = NON_MONEY_OBJECT.matcher(lower);
        if (!m.find() || parser.parseIndonesianAmount(lower) != null) {
            return Optional.empty();
        }
        return Optional.of(m.group(1));
    }

    private static boolean isScheduled(String lower) {
        Matcher future = FUTURE.matcher(lower);
        if (!future.find() || NOW.matcher(lower).find() || PAST_TIME.matcher(lower).find()) {
            return false;
        }
        Matcher verb = TX_VERB.matcher(lower);
        if (!verb.find() || future.start() < verb.start()) {
            return true;
        }
        return !PURPOSE.matcher(lower.substring(verb.end(), future.start())).find();
    }

    private static Kind smallTalk(String lower) {
        String[] tokens = lower.split("[^\\p{L}\\p{N}]+");
        boolean sawAck = false;
        boolean sawGreeting = false;
        boolean sawAny = false;
        for (String t : tokens) {
            if (t.isEmpty()) {
                continue;
            }
            sawAny = true;
            if (GREETING_WORDS.contains(t)) {
                sawGreeting = true;
            } else if (ACK_WORDS.contains(t)) {
                sawAck = true;
            } else if (!SOFT_WORDS.contains(t)) {
                return Kind.NONE;
            }
        }
        if (!sawAny) {
            return Kind.NONE;
        }
        if (sawGreeting) {
            return Kind.GREETING;
        }
        return sawAck ? Kind.ACKNOWLEDGEMENT : Kind.NONE;
    }
}
