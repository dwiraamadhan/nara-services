package id.bni.nara.module.assistant.parser;

import id.bni.nara.common.util.FuzzyMatchUtil;
import id.bni.nara.common.util.IdrFormatter;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.assistant.model.constants.ConfirmationReplyEnum;
import id.bni.nara.module.assistant.model.dto.internal.FollowUpSlots;
import id.bni.nara.module.assistant.model.dto.internal.RelativeAmount;
import id.bni.nara.module.assistant.model.dto.internal.SuggestedRecipient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure stateless NLP/regex parser for Indonesian transfer follow-up revisions,
 * relative amount arithmetic, confirmation replies, and source account phrase matching.
 */
@Component
@RequiredArgsConstructor
public class TransferFollowUpParser {

    private static final int ACCOUNT_TAIL_LENGTH = 4;
    private static final int MIN_TOKEN_LENGTH = 2;
    private static final int MIN_FUZZY_TOKEN_LENGTH = 4;
    private static final int MAX_FUZZY_DISTANCE = 1;
    private static final double SCORE_TIE_EPSILON = 1e-9;
    private static final long DOUBLE_MULTIPLIER = 2L;
    private static final long HALF_DIVISOR = 2L;

    private static final Pattern REL_ADD = Pattern.compile(
            "\\b(?:tambah(?:in|kan|i)?|ditambah(?:in)?|plus|naik(?:in|kan)?|dinaikin)\\b"
                    + "(?!\\s+(?:jadi|jadinya|ke)\\b)(?:\\s+lagi)?\\s+(?:rp\\.?\\s*)?(?=\\S)");
    private static final Pattern REL_SUB = Pattern.compile(
            "\\b(?:kurang(?:in|i|kan)?|dikurang(?:in|i)?|potong|minus|turun(?:in|kan)?|diturunin)\\b"
                    + "(?!\\s+(?:jadi|jadinya|ke|lebih)\\b)(?:\\s+lagi)?\\s+(?:rp\\.?\\s*)?(?=\\S)");
    private static final Pattern REL_DOUBLE = Pattern.compile(
            "\\b(?:dua\\s+kali(?:\\s+lipat)?(?:nya)?|2\\s*x|2\\s+kali|dobel(?:in)?|double)\\b");
    private static final Pattern REL_HALF = Pattern.compile(
            "\\b(?:setengahnya|separuhnya|separuh|setengah\\s+(?:aja|saja|dari|nya|deh)|(?:jadi|jadiin)\\s+setengah)\\b"
                    + "(?!\\s*(?:juta|jt|ribu|rb|k)\\b)");

    private static final Pattern SOURCE_PHRASE = Pattern.compile(
            "\\b(?:(?:pakai|pake|pakek|dari|via|lewat)\\s+(?:rekening|rek|akun)?"
                    + "|(?:ganti|pindah)\\s+(?:ke\\s+)?(?:rekening|rek|akun))"
                    + "\\s*(\\d{4,}|\\p{L}[\\p{L} ]{0,30})",
            Pattern.CASE_INSENSITIVE
    );
    private static final Set<String> SOURCE_STOPWORDS = Set.of(
            "rekening", "rek", "akun", "tabungan", "yang", "aja", "deh", "dong",
            "ya", "sih", "nih", "saja", "ku", "aku", "saya"
    );
    private static final Pattern DIGITS = Pattern.compile("\\d{4,}");
    private static final Pattern REPLY_YES = Pattern.compile(
            "^(?:iya+|iy|ya+|y|yes|yup|yap|yoi|betul|benar|bener|ok|oke|okay|okey|sip|lanjut|boleh|setuju|mantap|gas)\\b");
    private static final Pattern REPLY_NO = Pattern.compile(
            "^(?:bukan|tidak|enggak|engga|nggak|ngga|gak|ga|salah|batal|cancel|no|jangan)\\b");
    private static final Set<String> NAME_STOPWORDS = Set.of(
            "iya", "ya", "yang", "itu", "aja", "deh", "dong", "si", "ke",
            "kak", "pak", "bu", "mas", "mbak", "maksud", "maksudnya", "aku"
    );
    private static final Pattern AMOUNT_TOKEN = Pattern.compile("(?:rp)?\\d+(?:[.,]\\d+)*(?:rb|rbu|ribu|rebu|k|jt|jeti|juta)?");
    private static final Set<String> REVISION_WORDS = Set.of(
            "jadi", "jadinya", "aja", "saja", "deh", "dong", "ya", "yah", "eh", "sih", "nih", "yaudah", "udah", "ok", "oke",
            "ganti", "ubah", "diganti", "diubah", "nominal", "nominalnya", "transfer", "transfernya", "kirim", "kirimnya",
            "rp", "rupiah", "mau", "tolong", "kok", "gak", "nggak", "ga", "tapi", "bukan", "kalo", "kalau", "dulu",
            "cukup", "segitu", "aku", "saya", "ku", "sebesar", "senilai",
            "naikin", "dinaikin", "turunin", "diturunin", "tambahin", "kurangin",
            "setengah", "sejuta", "seratus", "gopek", "cepek", "gocap", "seceng", "noceng", "goceng", "ceban", "goban",
            "satu", "dua", "tiga", "empat", "lima", "enam", "tujuh", "delapan", "sembilan", "sepuluh",
            "puluh", "ratus", "ribu", "juta", "rb", "jt", "k"
    );

    private static final Pattern NON_LETTER_SEPARATOR = Pattern.compile("[^\\p{L}]+");
    private static final Pattern LEADING_NON_LETTERS = Pattern.compile("^[^\\p{L}]+");
    private static final Pattern REVISION_SPLIT_PATTERN = Pattern.compile("[\\s,!?]+");
    private static final Pattern WHITESPACE_SPLIT_PATTERN = Pattern.compile("\\s+");

    private final Tier0IndonesianParser tier0Parser;

    public ConfirmationReplyEnum classifyReply(String message) {
        if (message == null) {
            return ConfirmationReplyEnum.NONE;
        }
        String normalized = LEADING_NON_LETTERS
                .matcher(message.toLowerCase(Locale.ROOT).trim())
                .replaceFirst("");
        if (REPLY_NO.matcher(normalized).find()) {
            return ConfirmationReplyEnum.NO;
        }
        if (REPLY_YES.matcher(normalized).find()) {
            return ConfirmationReplyEnum.YES;
        }
        return ConfirmationReplyEnum.NONE;
    }

    public Optional<SuggestedRecipient> pickCandidateByName(String message, List<SuggestedRecipient> candidates) {
        if (message == null || candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        Set<String> messageTokens = extractNameTokens(message);
        SuggestedRecipient bestCandidate = null;
        int bestOverlapCount = 0;
        boolean hasScoreTie = false;

        for (SuggestedRecipient candidate : candidates) {
            Set<String> candidateTokens = extractCandidateTokens(candidate);
            int overlapCount = countTokenOverlap(messageTokens, candidateTokens);
            if (overlapCount > bestOverlapCount) {
                bestCandidate = candidate;
                bestOverlapCount = overlapCount;
                hasScoreTie = false;
            } else if (overlapCount == bestOverlapCount && overlapCount > 0) {
                hasScoreTie = true;
            }
        }
        return (bestCandidate == null || hasScoreTie) ? Optional.empty() : Optional.of(bestCandidate);
    }

    public Optional<RelativeAmount> parseRelativeAmount(String message, Long currentAmount) {
        if (message == null || currentAmount == null || currentAmount <= 0) {
            return Optional.empty();
        }
        String normalized = message.toLowerCase(Locale.ROOT);
        return tryParseAddition(normalized, currentAmount)
                .or(() -> tryParseSubtraction(normalized, currentAmount))
                .or(() -> tryParseDouble(normalized, currentAmount))
                .or(() -> tryParseHalf(normalized, currentAmount));
    }

    public FollowUpSlots extractSlots(String message, List<Account> activeAccounts) {
        if (message == null || message.isBlank()) {
            return FollowUpSlots.empty();
        }
        String remainingMessage = message;
        Account matchedSourceAccount = null;
        Matcher sourceMatcher = SOURCE_PHRASE.matcher(message);
        if (sourceMatcher.find()) {
            Optional<Account> resolvedAccount = resolveSourceAccount(sourceMatcher.group(1), activeAccounts);
            if (resolvedAccount.isPresent()) {
                matchedSourceAccount = resolvedAccount.get();
                // Strip the source phrase so "ganti ke rekening bisnis" is not read as recipient "rekening bisnis".
                remainingMessage = (message.substring(0, sourceMatcher.start())
                        + " " + message.substring(sourceMatcher.end())).trim();
            }
        }
        // Parsed after stripping the source phrase so account digits ("pakai rekening 0002") are not an amount.
        Long parsedAmount = tier0Parser.parseIndonesianAmount(remainingMessage);
        String recipientQuery = tier0Parser.extractRecipientQuery(remainingMessage);
        return new FollowUpSlots(parsedAmount, recipientQuery, matchedSourceAccount);
    }

    public boolean isBareAmountRevision(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        boolean sawAmountToken = false;
        for (String token : REVISION_SPLIT_PATTERN.split(message.toLowerCase(Locale.ROOT))) {
            if (token.isEmpty()) {
                continue;
            }
            if (AMOUNT_TOKEN.matcher(token).matches()) {
                sawAmountToken = true;
                continue;
            }
            if (!REVISION_WORDS.contains(token)) {
                return false;
            }
        }
        return sawAmountToken || tier0Parser.parseIndonesianAmount(message) != null;
    }

    public Optional<Account> resolveSourceAccount(String phrase, List<Account> activeAccounts) {
        if (phrase == null || activeAccounts == null || activeAccounts.isEmpty()) {
            return Optional.empty();
        }
        String normalizedPhrase = phrase.toLowerCase(Locale.ROOT).trim();
        Matcher digitMatcher = DIGITS.matcher(normalizedPhrase);
        if (digitMatcher.find()) {
            return matchAccountByTrailingDigits(digitMatcher.group(), activeAccounts);
        }

        List<String> phraseTokens = extractSourcePhraseTokens(normalizedPhrase);
        if (phraseTokens.isEmpty()) {
            return Optional.empty();
        }

        Account bestAccount = null;
        double bestScore = 0.0;
        boolean hasScoreTie = false;

        for (Account account : activeAccounts) {
            double score = scoreAccountProductMatch(account, phraseTokens);
            if (score <= 0.0) {
                continue;
            }
            if (score > bestScore + SCORE_TIE_EPSILON) {
                bestAccount = account;
                bestScore = score;
                hasScoreTie = false;
            } else if (Math.abs(score - bestScore) <= SCORE_TIE_EPSILON) {
                hasScoreTie = true;
            }
        }
        return (bestAccount == null || hasScoreTie) ? Optional.empty() : Optional.of(bestAccount);
    }

    private Optional<RelativeAmount> tryParseAddition(String normalizedMessage, long currentAmount) {
        Matcher addMatcher = REL_ADD.matcher(normalizedMessage);
        if (!addMatcher.find()) {
            return Optional.empty();
        }
        Long delta = tier0Parser.parseIndonesianAmount(normalizedMessage.substring(addMatcher.start()));
        if (delta == null) {
            return Optional.empty();
        }
        try {
            long updatedAmount = Math.addExact(currentAmount, delta);
            String note = IdrFormatter.formatIdr(currentAmount)
                    + " + " + IdrFormatter.formatIdr(delta)
                    + " = " + IdrFormatter.formatIdr(updatedAmount);
            return Optional.of(new RelativeAmount(updatedAmount, note));
        } catch (ArithmeticException ex) {
            String note = IdrFormatter.formatIdr(currentAmount) + " + " + IdrFormatter.formatIdr(delta);
            return Optional.of(new RelativeAmount(null, note));
        }
    }

    private Optional<RelativeAmount> tryParseSubtraction(String normalizedMessage, long currentAmount) {
        Matcher subMatcher = REL_SUB.matcher(normalizedMessage);
        if (!subMatcher.find()) {
            return Optional.empty();
        }
        Long delta = tier0Parser.parseIndonesianAmount(normalizedMessage.substring(subMatcher.start()));
        if (delta == null) {
            return Optional.empty();
        }
        long updatedAmount = currentAmount - delta;
        boolean positiveResult = updatedAmount > 0;
        String note = IdrFormatter.formatIdr(currentAmount)
                + " - " + IdrFormatter.formatIdr(delta)
                + (positiveResult ? " = " + IdrFormatter.formatIdr(updatedAmount) : "");
        return Optional.of(new RelativeAmount(positiveResult ? updatedAmount : null, note));
    }

    private Optional<RelativeAmount> tryParseDouble(String normalizedMessage, long currentAmount) {
        if (!REL_DOUBLE.matcher(normalizedMessage).find() || tier0Parser.parseIndonesianAmount(normalizedMessage) != null) {
            return Optional.empty();
        }
        try {
            long updatedAmount = Math.multiplyExact(currentAmount, DOUBLE_MULTIPLIER);
            String note = DOUBLE_MULTIPLIER + " x " + IdrFormatter.formatIdr(currentAmount)
                    + " = " + IdrFormatter.formatIdr(updatedAmount);
            return Optional.of(new RelativeAmount(updatedAmount, note));
        } catch (ArithmeticException ex) {
            String note = DOUBLE_MULTIPLIER + " x " + IdrFormatter.formatIdr(currentAmount);
            return Optional.of(new RelativeAmount(null, note));
        }
    }

    private Optional<RelativeAmount> tryParseHalf(String normalizedMessage, long currentAmount) {
        if (!REL_HALF.matcher(normalizedMessage).find() || tier0Parser.parseIndonesianAmount(normalizedMessage) != null) {
            return Optional.empty();
        }
        long updatedAmount = currentAmount / HALF_DIVISOR;
        String note = IdrFormatter.formatIdr(currentAmount)
                + " / " + HALF_DIVISOR + " = " + IdrFormatter.formatIdr(updatedAmount);
        return Optional.of(new RelativeAmount(updatedAmount > 0 ? updatedAmount : null, note));
    }

    private Set<String> extractNameTokens(String message) {
        Set<String> tokens = new HashSet<>();
        for (String token : NON_LETTER_SEPARATOR.split(message.toLowerCase(Locale.ROOT))) {
            if (token.length() >= MIN_TOKEN_LENGTH && !NAME_STOPWORDS.contains(token)) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    private Set<String> extractCandidateTokens(SuggestedRecipient candidate) {
        Set<String> candidateTokens = new HashSet<>();
        for (String rawName : new String[]{candidate.aliasName(), candidate.accountHolderName()}) {
            if (rawName != null) {
                candidateTokens.addAll(List.of(NON_LETTER_SEPARATOR.split(rawName.toLowerCase(Locale.ROOT))));
            }
        }
        return candidateTokens;
    }

    private int countTokenOverlap(Set<String> messageTokens, Set<String> candidateTokens) {
        int overlapCount = 0;
        for (String token : messageTokens) {
            if (candidateTokens.contains(token)) {
                overlapCount++;
            }
        }
        return overlapCount;
    }

    private Optional<Account> matchAccountByTrailingDigits(String digits, List<Account> activeAccounts) {
        String tail = digits.length() > ACCOUNT_TAIL_LENGTH
                ? digits.substring(digits.length() - ACCOUNT_TAIL_LENGTH)
                : digits;
        List<Account> matchingAccounts = activeAccounts.stream()
                .filter(account -> account.getAccountNumber() != null && account.getAccountNumber().endsWith(tail))
                .toList();
        return matchingAccounts.size() == 1 ? Optional.of(matchingAccounts.getFirst()) : Optional.empty();
    }

    private List<String> extractSourcePhraseTokens(String normalizedPhrase) {
        List<String> phraseTokens = new ArrayList<>();
        for (String token : NON_LETTER_SEPARATOR.split(normalizedPhrase)) {
            if (token.length() >= MIN_TOKEN_LENGTH && !SOURCE_STOPWORDS.contains(token)) {
                phraseTokens.add(token);
            }
        }
        return phraseTokens;
    }

    private double scoreAccountProductMatch(Account account, List<String> phraseTokens) {
        if (account.getProductName() == null) {
            return 0.0;
        }
        List<String> productTokens = List.of(
                WHITESPACE_SPLIT_PATTERN.split(account.getProductName().toLowerCase(Locale.ROOT).trim())
        );
        int matchedTokenCount = 0;
        for (String phraseToken : phraseTokens) {
            if (matchesAnyProductToken(phraseToken, productTokens)) {
                matchedTokenCount++;
            }
        }
        if (matchedTokenCount == 0) {
            return 0.0;
        }
        // Jaccard over tokens: "taplus" prefers the plain "TAPLUS" account over "TAPLUS BISNIS".
        return (double) matchedTokenCount / (phraseTokens.size() + productTokens.size() - matchedTokenCount);
    }

    private boolean matchesAnyProductToken(String phraseToken, List<String> productTokens) {
        for (String productToken : productTokens) {
            boolean fuzzyMatch = phraseToken.length() >= MIN_FUZZY_TOKEN_LENGTH
                    && productToken.length() >= MIN_FUZZY_TOKEN_LENGTH
                    && FuzzyMatchUtil.osaDistance(phraseToken, productToken) <= MAX_FUZZY_DISTANCE;
            if (phraseToken.equals(productToken) || fuzzyMatch) {
                return true;
            }
        }
        return false;
    }
}
