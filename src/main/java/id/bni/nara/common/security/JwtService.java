package id.bni.nara.common.security;

import id.bni.nara.common.config.SecurityProperties;
import id.bni.nara.common.constants.ErrorCodeEnum;
import id.bni.nara.common.exception.error.BusinessException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.Getter;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;

@Getter
@Service
public class JwtService {

    private static final int MIN_HMAC_KEY_BYTES = 32;

    private final SecretKey signingKey;
    private final long accessExpSeconds;

    public JwtService(SecurityProperties props) {
        this.signingKey = createSigningKey(props.jwtSecret());
        this.accessExpSeconds = props.accessExpSeconds();
    }

    private static SecretKey createSigningKey(String rawSecret) {
        if (rawSecret == null || rawSecret.isBlank()) {
            throw new IllegalArgumentException("JWT secret must not be blank.");
        }
        byte[] keyBytes = rawSecret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_HMAC_KEY_BYTES) {
            throw new IllegalArgumentException(
                    "JWT secret must be at least " + MIN_HMAC_KEY_BYTES + " bytes (256-bit) for HS256."
            );
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String issueAccessToken(String userId, String email, String role, String sessionId) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(accessExpSeconds);
        return Jwts.builder()
                .subject(userId)
                .claim("email", email)
                .claim("role", role)
                .claim("sid", sessionId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(signingKey)
                .compact();
    }

    public AuthPrincipal parseAccessToken(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String userId = claims.getSubject();
            String email = claims.get("email", String.class);
            String role = claims.get("role", String.class);
            String sessionId = claims.get("sid", String.class);
            if (userId == null || role == null) {
                throw new BusinessException(ErrorCodeEnum.UNAUTHORIZED, "Token tidak valid.");
            }
            return new AuthPrincipal(userId, email, role, sessionId);
        } catch (ExpiredJwtException ex) {
            throw new BusinessException(ErrorCodeEnum.TOKEN_EXPIRED, "Sesi login telah berakhir. Memperbarui token...");
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BusinessException(ErrorCodeEnum.UNAUTHORIZED, "Token otorisasi tidak valid.");
        }
    }

}
