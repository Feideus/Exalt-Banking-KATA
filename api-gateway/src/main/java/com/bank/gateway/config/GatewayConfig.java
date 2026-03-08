package com.bank.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * API Gateway configuration.
 *
 * Features:
 * 1. IP-based rate limiting via Redis (prevents DDoS and API abuse)
 * 2. Circuit breaker fallbacks (fail-fast instead of cascading failures)
 * 3. Request/Response logging for audit trail
 */
@Configuration
public class GatewayConfig {

    /**
     * Rate limit key: resolve by IP address.
     * In production, use JWT sub (user ID) for per-user rate limiting.
     */
    @Bean
    public KeyResolver ipKeyResolver() {
        return exchange -> Mono.just(
            exchange.getRequest().getRemoteAddress() != null
                ? exchange.getRequest().getRemoteAddress().getAddress().getHostAddress()
                : "unknown"
        );
    }

    @Bean
    public RedisRateLimiter redisRateLimiter() {
        // 100 requests/sec replenishment, 200 burst capacity
        return new RedisRateLimiter(100, 200);
    }

    // ── Fallback Controller ───────────────────────────────────────────────
    @RestController
    static class FallbackController {

        @RequestMapping("/fallback/account-service")
        public Mono<ServiceUnavailableResponse> accountServiceFallback(ServerWebExchange exchange) {
            exchange.getResponse().setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
            return Mono.just(new ServiceUnavailableResponse(
                "account-service",
                "Account service is temporarily unavailable. Please try again shortly."
            ));
        }

        @RequestMapping("/fallback/transaction-service")
        public Mono<ServiceUnavailableResponse> transactionServiceFallback(ServerWebExchange exchange) {
            exchange.getResponse().setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
            return Mono.just(new ServiceUnavailableResponse(
                "transaction-service",
                "Transaction history is temporarily unavailable. Your funds are safe."
            ));
        }
    }

    record ServiceUnavailableResponse(String service, String message) {}
}
