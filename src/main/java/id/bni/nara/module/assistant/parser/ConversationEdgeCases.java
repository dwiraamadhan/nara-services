package id.bni.nara.module.assistant.parser;

import org.springframework.stereotype.Component;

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
 *   <li>{@link Kind#ACKNOWLEDGEMENT} / {@link Kind#GREETING}: "oke makasih", "halo nara"</li>
 * </ul>
 */
@Component
public class ConversationEdgeCases {

    public enum Kind { NONE, CANCEL, COMPLAINT, FUTURE_SCHEDULE, MULTI_AMOUNT, NON_MONEY_OBJECT, ACKNOWLEDGEMENT, GREETING }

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
                    + "|\\b(?:refund|komplain|keluhan|balikin\\s+uang|kembalikan\\s+uang|(?:uang|duit)(?:ku|nya)?\\s+(?:aku\\s+|saya\\s+)?(?:hilang|raib|ilang|lenyap))\\b");
    /** "tadi aku transfer ke andi 200rb": reporting a past transfer, unless it is a question about history. */
    private static final Pattern PAST_TRANSFER = Pattern.compile(
            "\\b(?:udah|sudah|sdh|tadi|kemarin|kemaren|barusan)\\s+(?:aku\\s+|saya\\s+|gw\\s+|gue\\s+|ku\\s+)?(?:transfer|kirim|tf|isi|topup)");
    private static final Pattern HISTORY_QUESTION = Pattern.compile(
            "\\b(?:berapa|siapa|kapan|apa\\s+aja|apa\\s+saja|total|riwayat|mutasi|histori|history|cek)\\b|\\?");

    private static final Pattern FUTURE = Pattern.compile(
            "\\b(?:besok|besuk|lusa|nanti\\s+(?:pagi|siang|sore|malam|malem)|tanggal\\s+\\d{1,2}|tgl\\s+\\d{1,2}|jam\\s+\\d{1,2})\\b");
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
            "wkwk", "wkwkwk", "haha", "hehe", "good", "nice", "keren");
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
        String lower = parser.normalizeTypos(message.toLowerCase().trim());
        boolean txVerb = TX_VERB.matcher(lower).find();

        Matcher cancel = CANCEL.matcher(lower);
        if (cancel.find() && !CORRECTION_AFTER.matcher(lower.substring(cancel.end())).find()) {
            return Kind.CANCEL;
        }
        if (COMPLAINT.matcher(lower).find()
                || (PAST_TRANSFER.matcher(lower).find() && !HISTORY_QUESTION.matcher(lower).find())) {
            return Kind.COMPLAINT;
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
        if (!future.find() || NOW.matcher(lower).find()) {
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
