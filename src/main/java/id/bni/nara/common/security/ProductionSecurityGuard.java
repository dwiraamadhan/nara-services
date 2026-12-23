package id.bni.nara.common.security;

import id.bni.nara.common.config.SecurityProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Fails fast on startup outside dev/test profiles when placeholder JWT secrets are configured.
 */
@Component
@Profile("!dev & !test")
public class ProductionSecurityGuard {

    private static final String PLACEHOLDER_MARKER = "change-this";

    public ProductionSecurityGuard(SecurityProperties props) {
        String jwtSecret = props.jwtSecret();
        if (jwtSecret != null && jwtSecret.toLowerCase(Locale.ROOT).contains(PLACEHOLDER_MARKER)) {
            throw new IllegalStateException(
                    "NARA_JWT_SECRET must not use a placeholder value outside dev/test profiles."
            );
        }
    }
}
