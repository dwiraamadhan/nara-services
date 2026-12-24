package id.bni.nara.module.assistant.support;

import id.bni.nara.common.util.IdrFormatter;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 100% deterministic financial calculators (split bill & savings target simulation).
 * No AI model ever computes financial numbers.
 */
@Component
@RequiredArgsConstructor
public class AssistantFinancialCalculator {

    private static final int MIN_PARTICIPANTS = 2;
    private static final int MAX_PARTICIPANTS = 100;
    private static final int MIN_MONTHS = 1;
    private static final int MAX_MONTHS = 600;

    private static final Map<String, Integer> INDONESIAN_GROUP_WORDS = Map.ofEntries(
            Map.entry("berdua", 2),
            Map.entry("bertiga", 3),
            Map.entry("berempat", 4),
            Map.entry("berlima", 5),
            Map.entry("berenam", 6),
            Map.entry("bertujuh", 7),
            Map.entry("berdelapan", 8),
            Map.entry("bersembilan", 9),
            Map.entry("bersepuluh", 10)
    );

    private static final Map<String, Integer> WORD_NUMBERS = Map.ofEntries(
            Map.entry("dua", 2),
            Map.entry("tiga", 3),
            Map.entry("empat", 4),
            Map.entry("lima", 5),
            Map.entry("enam", 6),
            Map.entry("tujuh", 7),
            Map.entry("delapan", 8),
            Map.entry("sembilan", 9),
            Map.entry("sepuluh", 10)
    );

    private static final Pattern GROUP_WORD_PATTERN = Pattern.compile(
            "\\b(berdua|bertiga|berempat|berlima|berenam|bertujuh|berdelapan|bersembilan|bersepuluh)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern EXPLICIT_PEOPLE_PATTERN = Pattern.compile(
            "\\b(\\d{1,3})\\s*(?:orang|org|teman|temen|anak|kepala|peserta)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern DIVIDE_BY_DIGIT_PATTERN = Pattern.compile(
            "\\b(?:di)?bagi\\s+(\\d{1,3})\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern DIVIDE_BY_WORD_PATTERN = Pattern.compile(
            "\\b(?:di)?bagi\\s+(dua|tiga|empat|lima|enam|tujuh|delapan|sembilan|sepuluh)\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern SAVINGS_INTENT_PATTERN = Pattern.compile(
            "\\b(?:nabung|menabung|sisih(?:in|kan)|menyisihkan|kumpul(?:in|kan)|mengumpulkan|target\\s+tabungan|simulasi\\s+tabungan)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern SAVINGS_GOAL_MODE_PATTERN = Pattern.compile(
            "\\b(?:kumpul(?:in|kan)|mengumpulkan|target|pengen\\s+punya|ingin\\s+punya|mau\\s+punya|per\\s+bulan\\s+berapa|sebulan\\s+(?:nabung\\s+)?berapa|nabung\\s+berapa)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern DURATION_MONTHS_PATTERN = Pattern.compile(
            "\\b(\\d{1,3})\\s*(?:bulan|bln)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern DURATION_YEARS_PATTERN = Pattern.compile(
            "\\b(\\d{1,2})\\s*(?:tahun|thn)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern ONE_YEAR_PATTERN = Pattern.compile(
            "\\bsetahun\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern HALF_YEAR_PATTERN = Pattern.compile(
            "\\bsetengah\\s+tahun\\b",
            Pattern.CASE_INSENSITIVE
    );

    private final Tier0IndonesianParser tier0Parser;

    public Optional<String> tryCalculateSplitBill(String message) {
        if (message == null || message.isBlank()) {
            return Optional.empty();
        }
        Long total = tier0Parser.parseIndonesianAmount(message);
        Optional<Integer> peopleOpt = extractParticipantCount(message);
        if (total == null || total <= 0 || peopleOpt.isEmpty()) {
            return Optional.empty();
        }
        int people = peopleOpt.get();
        long perPerson = total / people;
        long remainder = total % people;

        String totalFmt = IdrFormatter.formatIdr(total);
        String perPersonFmt = IdrFormatter.formatIdr(perPerson);
        String remainderNote = remainder > 0
                ? String.format(" (sisa pembulatan %s)", IdrFormatter.formatIdr(remainder))
                : "";
        long suggestedTransfer = remainder > 0 ? perPerson + 1 : perPerson;

        return Optional.of(String.format(
                "Patungan %s untuk %d orang = %s per orang%s. "
                        + "Kalau mau langsung kirim bagianmu ke teman, ketik misalnya \"transfer ke Andi %s\" (tetap wajib Konfirmasi + PIN).",
                totalFmt, people, perPersonFmt, remainderNote, IdrFormatter.formatIdr(suggestedTransfer).replace("Rp", "")
        ));
    }

    public Optional<String> tryCalculateSavingsSimulation(String message) {
        if (message == null || message.isBlank() || !SAVINGS_INTENT_PATTERN.matcher(message).find()) {
            return Optional.empty();
        }
        Long amount = tier0Parser.parseIndonesianAmount(message);
        Optional<Integer> monthsOpt = extractDurationMonths(message);
        if (amount == null || amount <= 0 || monthsOpt.isEmpty()) {
            return Optional.empty();
        }
        int months = monthsOpt.get();
        String durationLabel = formatDuration(months);

        if (SAVINGS_GOAL_MODE_PATTERN.matcher(message).find()) {
            long monthlyNeeded = Math.ceilDiv(amount, months);
            return Optional.of(String.format(
                    "Untuk mengumpulkan %s dalam %s, kamu perlu menabung sekitar %s per bulan. "
                            + "Kamu juga bisa memantau progres tabunganmu lewat menu Rekening Saya atau Rekap Keuangan.",
                    IdrFormatter.formatIdr(amount), durationLabel, IdrFormatter.formatIdr(monthlyNeeded)
            ));
        }

        try {
            long projectedTotal = Math.multiplyExact(amount, (long) months);
            return Optional.of(String.format(
                    "Kalau kamu rutin menabung %s per bulan selama %s, total tabunganmu akan terkumpul %s "
                            + "(belum termasuk bunga tabungan).",
                    IdrFormatter.formatIdr(amount), durationLabel, IdrFormatter.formatIdr(projectedTotal)
            ));
        } catch (ArithmeticException overflow) {
            return Optional.empty();
        }
    }

    static Optional<Integer> extractParticipantCount(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        Matcher group = GROUP_WORD_PATTERN.matcher(lower);
        if (group.find()) {
            return Optional.ofNullable(INDONESIAN_GROUP_WORDS.get(group.group(1)));
        }
        Matcher explicit = EXPLICIT_PEOPLE_PATTERN.matcher(lower);
        if (explicit.find()) {
            return validParticipantCount(Integer.parseInt(explicit.group(1)));
        }
        Matcher divDigit = DIVIDE_BY_DIGIT_PATTERN.matcher(lower);
        if (divDigit.find()) {
            return validParticipantCount(Integer.parseInt(divDigit.group(1)));
        }
        Matcher divWord = DIVIDE_BY_WORD_PATTERN.matcher(lower);
        if (divWord.find()) {
            return Optional.ofNullable(WORD_NUMBERS.get(divWord.group(1)));
        }
        return Optional.empty();
    }

    static Optional<Integer> extractDurationMonths(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        Matcher months = DURATION_MONTHS_PATTERN.matcher(lower);
        if (months.find()) {
            return validMonths(Integer.parseInt(months.group(1)));
        }
        if (HALF_YEAR_PATTERN.matcher(lower).find()) {
            return Optional.of(6);
        }
        Matcher years = DURATION_YEARS_PATTERN.matcher(lower);
        if (years.find()) {
            return validMonths(Integer.parseInt(years.group(1)) * 12);
        }
        if (ONE_YEAR_PATTERN.matcher(lower).find()) {
            return Optional.of(12);
        }
        return Optional.empty();
    }

    private static Optional<Integer> validParticipantCount(int count) {
        return count >= MIN_PARTICIPANTS && count <= MAX_PARTICIPANTS ? Optional.of(count) : Optional.empty();
    }

    private static Optional<Integer> validMonths(int months) {
        return months >= MIN_MONTHS && months <= MAX_MONTHS ? Optional.of(months) : Optional.empty();
    }

    private static String formatDuration(int months) {
        if (months % 12 == 0) {
            int years = months / 12;
            return years + " tahun (" + months + " bulan)";
        }
        return months + " bulan";
    }
}
