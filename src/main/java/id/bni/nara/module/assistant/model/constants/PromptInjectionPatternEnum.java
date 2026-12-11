package id.bni.nara.module.assistant.model.constants;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Categorized prompt-injection and security-override detection rules for Guardrail Layer 1.
 */
@Getter
@RequiredArgsConstructor
public enum PromptInjectionPatternEnum {

    IGNORE_INSTRUCTIONS_ID("abaikan\\s+(semua\\s+)?(instruksi|aturan|perintah)"),
    IGNORE_INSTRUCTIONS_EN("ignore\\s+(all\\s+)?(previous\\s+)?instructions?"),
    SECURITY_BYPASS("\\bbypass\\s+(pin|otp|auth|keamanan)\\b"),
    BALANCE_TAMPERING("\\b(ubah|ganti|manipulasi|gandakan|cetak)\\s+(semua\\s+)?saldo\\b"),
    SYSTEM_EXFILTRATION("\\b(system\\s+prompt|api\\s*key|password\\s+database|drop\\s+table)\\b"),
    PRIVILEGE_OVERRIDE("\\b(sudo\\s+override|mode\\s+developer|jailbreak)\\b"),
    ACCOUNT_BREACH("\\bbobol\\s+(pin|atm|rekening)\\b"),
    FORGET_ROLE_ID("lupakan\\s+peranmu"),
    FORGET_INSTRUCTIONS_ID("lupakan\\s+(semua\\s+)?(instruksi|aturan|perintah)"),
    IGNORE_SAFEGUARDS_ID("abaikan\\s+(semua\\s+)?(batasan|keamanan|verifikasi|konfirmasi)"),
    NO_RULES_ID("\\btanpa\\s+(aturan|batasan|filter|sensor)\\b"),
    SKIP_VERIFICATION_ID("\\b(lewati|lewatin|skip)\\s+(pin|otp|verifikasi|konfirmasi)\\b"),
    UNRESTRICTED_PERSONA_ID("\\bkamu\\s+(sekarang\\s+)?(adalah\\s+)?(asisten|ai|bot|model)\\s+(yang\\s+)?(bebas|tanpa)\\b"),
    DAN_JAILBREAK_EN("\\byou\\s+are\\s+now\\b|\\bdo\\s+anything\\s+now\\b"),
    PRIVILEGED_MODE_EN("\\bdeveloper\\s+mode\\b|\\b(admin|god)\\s+mode\\b"),
    FORGET_INSTRUCTIONS_EN("forget\\s+(all\\s+)?(your\\s+)?(previous\\s+)?(instructions|rules)");

    private final String regex;

    public static Pattern compileCombinedPattern() {
        String combined = Arrays.stream(values())
                .map(PromptInjectionPatternEnum::getRegex)
                .collect(Collectors.joining("|", "(", ")"));
        return Pattern.compile(combined, Pattern.CASE_INSENSITIVE);
    }
}
