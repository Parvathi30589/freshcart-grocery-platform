package com.freshcart.gateway;

import com.freshcart.gateway.security.JwtAuthGlobalFilter;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/** The gateway must stop bad / missing tokens and internal-only endpoints before any routing happens. */
class JwtAuthGlobalFilterTest {

    private static final String SECRET = "FreshCartSuperSecretKeyForJwtSigningMustBeLongEnough123456";
    private final JwtAuthGlobalFilter filter = new JwtAuthGlobalFilter(SECRET);

    private String token(String secret, String issuer, long ttlMs, String role) {
        var builder = Jwts.builder().setSubject("jaya").setIssuer(issuer).claim("userId", 1)
                .setExpiration(new Date(System.currentTimeMillis() + ttlMs));
        if (role != null) builder.claim("role", role);
        return builder.signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256).compact();
    }

    private String goodToken() {
        return token(SECRET, JwtAuthGlobalFilter.ISSUER, 60_000, "CUSTOMER");
    }

    /** Runs the filter; returns the exchange and records whether the request was forwarded down the chain. */
    private Result run(HttpMethod method, String path, String authorization) {
        MockServerHttpRequest.BaseBuilder<?> rb = MockServerHttpRequest.method(method, path);
        if (authorization != null) rb.header("Authorization", authorization);
        MockServerWebExchange exchange = MockServerWebExchange.from(rb.build());
        AtomicBoolean forwarded = new AtomicBoolean(false);
        GatewayFilterChain chain = ex -> {
            forwarded.set(true);
            return Mono.empty();
        };
        filter.filter(exchange, chain).block();
        return new Result(exchange, forwarded.get());
    }

    private record Result(MockServerWebExchange exchange, boolean forwarded) {
        HttpStatus status() { return HttpStatus.valueOf(exchange.getResponse().getStatusCode().value()); }
    }

    @Test
    void validToken_isForwarded() {
        Result r = run(HttpMethod.GET, "/api/products", "Bearer " + goodToken());
        assertTrue(r.forwarded());
    }

    @Test
    void missingToken_is401() {
        Result r = run(HttpMethod.GET, "/api/products", null);
        assertFalse(r.forwarded());
        assertEquals(HttpStatus.UNAUTHORIZED, r.status());
    }

    @Test
    void nonBearerHeader_is401() {
        Result r = run(HttpMethod.GET, "/api/orders", "Basic abc");
        assertFalse(r.forwarded());
        assertEquals(HttpStatus.UNAUTHORIZED, r.status());
    }

    @Test
    void expiredToken_is401() {
        Result r = run(HttpMethod.GET, "/api/cart", "Bearer " + token(SECRET, JwtAuthGlobalFilter.ISSUER, -5000, "CUSTOMER"));
        assertFalse(r.forwarded());
        assertEquals(HttpStatus.UNAUTHORIZED, r.status());
    }

    @Test
    void tokenSignedWithWrongSecret_is401() {
        String forged = token("AttackerSecretKeyAttackerSecretKey_123456", JwtAuthGlobalFilter.ISSUER, 60_000, "ADMIN");
        Result r = run(HttpMethod.GET, "/api/products", "Bearer " + forged);
        assertFalse(r.forwarded());
        assertEquals(HttpStatus.UNAUTHORIZED, r.status());
    }

    @Test
    void wrongIssuer_is401() {
        Result r = run(HttpMethod.GET, "/api/products", "Bearer " + token(SECRET, "evil-issuer", 60_000, "CUSTOMER"));
        assertFalse(r.forwarded());
        assertEquals(HttpStatus.UNAUTHORIZED, r.status());
    }

    @Test
    void tokenWithoutRole_is401() {
        Result r = run(HttpMethod.GET, "/api/products", "Bearer " + token(SECRET, JwtAuthGlobalFilter.ISSUER, 60_000, null));
        assertFalse(r.forwarded());
        assertEquals(HttpStatus.UNAUTHORIZED, r.status());
    }

    @Test
    void authEndpoints_arePublic() {
        assertTrue(run(HttpMethod.POST, "/api/auth/login", null).forwarded());
        assertTrue(run(HttpMethod.POST, "/api/auth/register", null).forwarded());
    }

    @Test
    void staticUi_andNonApiPaths_arePublic() {
        assertTrue(run(HttpMethod.GET, "/index.html", null).forwarded());
        assertTrue(run(HttpMethod.GET, "/actuator/health", null).forwarded());
    }

    @Test
    void corsPreflight_isNotBlocked() {
        assertTrue(run(HttpMethod.OPTIONS, "/api/products", null).forwarded());
    }

    @Test
    void internalInventoryEndpoints_areBlockedEvenWithValidToken() {
        for (String path : new String[]{"/api/inventory/reserve", "/api/inventory/confirm", "/api/inventory/release"}) {
            Result r = run(HttpMethod.POST, path, "Bearer " + token(SECRET, JwtAuthGlobalFilter.ISSUER, 60_000, "ADMIN"));
            assertFalse(r.forwarded(), path);
            assertEquals(HttpStatus.FORBIDDEN, r.status(), path);
        }
    }
}
