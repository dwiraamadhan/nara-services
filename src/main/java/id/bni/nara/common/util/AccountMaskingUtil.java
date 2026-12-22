package id.bni.nara.common.util;

public final class AccountMaskingUtil {

    private AccountMaskingUtil() {
    }

    public static String maskAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.isBlank()) {
            return "******";
        }
        String trimmed = accountNumber.trim();
        if (trimmed.length() <= 3) {
            return "******" + trimmed;
        }
        return "******" + trimmed.substring(trimmed.length() - 3);
    }

    /** {@code 081200001111} becomes {@code 0812****1111}; short or blank input is fully masked. */
    public static String maskPhoneNumber(String phoneNumber) {
        if (phoneNumber == null || phoneNumber.isBlank()) {
            return null;
        }
        String trimmed = phoneNumber.trim();
        if (trimmed.length() <= 8) {
            return "****" + trimmed.substring(Math.max(0, trimmed.length() - 2));
        }
        return trimmed.substring(0, 4) + "****" + trimmed.substring(trimmed.length() - 4);
    }

    public static String last4Digits(String accountNumber) {
        if (accountNumber == null || accountNumber.isBlank()) {
            return "0000";
        }
        String trimmed = accountNumber.trim();
        if (trimmed.length() <= 4) {
            return trimmed;
        }
        return trimmed.substring(trimmed.length() - 4);
    }

    public static String extractInitials(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "NN";
        }
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) {
            String p = parts[0].toUpperCase();
            return p.length() >= 2 ? p.substring(0, 2) : p;
        }
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
    }

    public static String maskFullName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "***";
        }
        String[] parts = fullName.trim().split("\\s+");
        StringBuilder masked = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                masked.append(' ');
            }
            String word = parts[i];
            if (word.length() <= 1) {
                masked.append(word);
            } else {
                masked.append(word.charAt(0));
                masked.append("*".repeat(word.length() - 1));
            }
        }
        return masked.toString();
    }
}
