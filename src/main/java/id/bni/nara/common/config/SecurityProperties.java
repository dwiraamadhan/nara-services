package id.bni.nara.common.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.Arrays;
import java.util.List;

@Validated
@ConfigurationProperties(prefix = "nara.security")
public record SecurityProperties(
        @NotBlank(message = "NARA_JWT_SECRET must not be blank")
        @Size(min = 32, message = "NARA_JWT_SECRET must be at least 32 characters (256-bit for HS256)")
        String jwtSecret,
        @Positive(message = "NARA_JWT_ACCESS_EXP_SECONDS must be positive")
        long accessExpSeconds,
        @Positive(message = "NARA_JWT_REFRESH_EXP_DAYS must be positive")
        long refreshExpDays,
        String corsAllowedOrigins
) {
    public List<String> allowedOriginList() {
        if (corsAllowedOrigins == null || corsAllowedOrigins.isBlank()) {
            return List.of("http://localhost:8081", "http://localhost:5173");
        }
        return Arrays.stream(corsAllowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
