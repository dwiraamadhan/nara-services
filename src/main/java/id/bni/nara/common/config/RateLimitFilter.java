package id.bni.nara.common.config;

import id.bni.nara.common.api.ApiResponse;
import id.bni.nara.common.constants.ErrorCodeEnum;
import id.bni.nara.common.exception.ErrorResponseFactory;
import id.bni.nara.common.security.AuthPrincipal;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper;

    public RateLimitFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        Integer limitPerMinute = limitForPath(path);
        if (limitPerMinute == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String subject = resolveSubjectKey(request);
        String bucketKey = path + ":" + subject;
        Bucket bucket = buckets.computeIfAbsent(bucketKey, k -> Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(limitPerMinute)
                        .refillGreedy(limitPerMinute, Duration.ofMinutes(1))
                        .build())
                .build());

        if (!bucket.tryConsume(1)) {
            response.setStatus(429);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            objectMapper.writeValue(response.getWriter(), ApiResponse.error(ErrorResponseFactory.build(
                    ErrorCodeEnum.RATE_LIMITED,
                    "Terlalu banyak permintaan. Tunggu sebentar sebelum mencoba lagi.",
                    path,
                    ErrorResponseFactory.generateTraceId(),
                    Map.of("retryAfterSeconds", 60),
                    null
            )));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private Integer limitForPath(String path) {
        return switch (path) {
            case "/api/v1/auth/login", "/api/v1/auth/biometric" -> 20;
            case "/api/v1/transfers/inquiry", "/api/v1/assistant/topup-bill/inquiry" -> 40;
            case "/api/v1/transfers/execute", "/api/v1/assistant/topup-bill/execute" -> 15;
            case "/api/v1/assistant/chat" -> 30;
            case "/api/v1/assistant/voice", "/api/v1/assistant/voice/transcribe" -> 10;
            default -> null;
        };
    }

    private String resolveSubjectKey(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthPrincipal principal) {
            return principal.userId();
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }
}
