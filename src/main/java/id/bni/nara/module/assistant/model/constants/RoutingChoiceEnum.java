package id.bni.nara.module.assistant.model.constants;

import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedAction;
import lombok.Getter;

import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Options NARA offers when the Tier-0 parser and the ONNX model read a message differently ("Maksud kamu mau
 * transfer uang atau lihat mutasi?"), and the short replies that pick one. The whole reply must be the choice:
 * "mutasi aja" answers the question, "mutasi bulan lalu" is a new message.
 */
@Getter
public enum RoutingChoiceEnum {

    TRANSFER(ParsedAction.TRANSFER, "transfer uang", "transfer",
            "(?:kirim\\s+)?(?:transfer|tf|trf)(?:\\s+uang)?|kirim(?:\\s+uang)?"),
    TOPUP_EWALLET(ParsedAction.TOPUP_EWALLET, "isi e-wallet", "top up",
            "top\\s*-?\\s*up(?:\\s+e-?\\s?wallet)?|isi(?:\\s+(?:ulang|saldo|e-?\\s?wallet))?|e-?\\s?wallet"),
    MUTATION_QUERY(ParsedAction.MUTATION_QUERY, "lihat mutasi", "mutasi",
            "mutasi(?:nya)?|riwayat(?:nya)?|transaksi(?:nya)?|pengeluaran(?:nya)?"),
    SPENDING_ANOMALY(ParsedAction.SPENDING_ANOMALY, "cek pengeluaran boros", "boros",
            "(?:pengeluaran\\s+)?boros(?:nya)?|lonjakan|anomali"),
    QUEST_PROGRESS(ParsedAction.QUEST_PROGRESS, "cek Quest", "quest",
            "quest(?:nya)?|misi(?:nya)?|tantangan(?:nya)?|reward");

    private final ParsedAction action;
    private final String label;
    private final String keyword;
    private final Pattern reply;

    RoutingChoiceEnum(ParsedAction action, String label, String keyword, String reply) {
        this.action = action;
        this.label = label;
        this.keyword = keyword;
        this.reply = Pattern.compile("(?i)\\s*(?:(?:aku|mau|yang|yg|itu|lihat|liat|cek)\\s+){0,3}(?:" + reply
                + ")(?:\\s+(?:aja|saja|dong|ya|deh|kak)){0,2}\\s*[.!]*\\s*");
    }

    public static Optional<RoutingChoiceEnum> of(ParsedAction action) {
        return Arrays.stream(values()).filter(choice -> choice.action == action).findFirst();
    }

    public static Optional<RoutingChoiceEnum> matchReply(String message) {
        return Arrays.stream(values()).filter(choice -> choice.reply.matcher(message).matches()).findFirst();
    }
}
