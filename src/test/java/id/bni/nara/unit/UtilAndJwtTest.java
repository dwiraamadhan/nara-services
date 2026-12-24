package id.bni.nara.unit;

import id.bni.nara.common.config.PiiRedactionLoggingFilter;
import id.bni.nara.common.config.SecurityProperties;
import id.bni.nara.common.constants.ErrorCodeEnum;
import id.bni.nara.common.exception.error.BusinessException;
import id.bni.nara.common.security.JwtService;
import id.bni.nara.common.security.ProductionSecurityGuard;
import id.bni.nara.common.util.AccountMaskingUtil;
import id.bni.nara.common.util.IdrFormatter;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UtilAndJwtTest {

    @Test
    void jwtSignsAndVerifiesClaimsAndDetectsInvalidTokens() {
        var props = new SecurityProperties("super-secret-jwt-key-minimum-32-chars", 900, 7, "");
        var jwtService = new JwtService(props);

        String token = jwtService.issueAccessToken("usr_01", "nara.demo@example.com", "CUSTOMER", "ses_01");
        var principal = jwtService.parseAccessToken(token);

        assertThat(principal.userId()).isEqualTo("usr_01");
        assertThat(principal.role()).isEqualTo("CUSTOMER");
        assertThat(principal.sessionId()).isEqualTo("ses_01");

        assertThatThrownBy(() -> jwtService.parseAccessToken("tampered.jwt.token"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCodeEnum.UNAUTHORIZED);
    }

    @Test
    void formatsIdrMasksAccountsAndRedactsSensitiveFields() {
        assertThat(IdrFormatter.formatIdr(500_000L)).isEqualTo("Rp500.000");
        assertThat(IdrFormatter.formatIdr(-1_500_000L)).isEqualTo("-Rp1.500.000");
        assertThat(AccountMaskingUtil.maskAccountNumber("1000000001")).isEqualTo("******001");
        assertThat(AccountMaskingUtil.last4Digits("880011223344")).isEqualTo("3344");
        assertThat(AccountMaskingUtil.extractInitials("Siti Rahmawati")).isEqualTo("SR");

        String raw = "{\"identifier\":\"nara\",\"pin\":\"123456\",\"refreshToken\":\"abc\"}";
        String redacted = PiiRedactionLoggingFilter.redact(raw);
        assertThat(redacted).doesNotContain("123456").doesNotContain("\"abc\"").contains("\"pin\":\"******\"");
    }

    @Test
    void jwtServiceRejectsBlankOrShortSecret() {
        assertThatThrownBy(() -> new JwtService(new SecurityProperties("   ", 900, 7, "")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must not be blank");

        assertThatThrownBy(() -> new JwtService(new SecurityProperties("short-secret", 900, 7, "")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void productionSecurityGuardRejectsPlaceholderSecret() {
        var placeholderProps = new SecurityProperties(
                "change-this-in-prod-to-a-64-char-random-secret-key-for-nara-bni", 900, 7, "");
        assertThatThrownBy(() -> new ProductionSecurityGuard(placeholderProps))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("placeholder");

        var strongProps = new SecurityProperties("a-very-strong-production-secret-key-at-least-32-bytes", 900, 7, "");
        assertThat(new ProductionSecurityGuard(strongProps)).isNotNull();
    }
}
