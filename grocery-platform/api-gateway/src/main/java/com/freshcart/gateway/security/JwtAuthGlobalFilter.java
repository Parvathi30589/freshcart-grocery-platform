package com.freshcart.gateway.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

/**
 * First line of defence: the gateway verifies the JWT (signature, expiry, issuer) BEFORE any request is
 * routed, so unauthenticated traffic never reaches a microservice. Each service still re-validates the token
 * (defence in depth) and enforces role-based access itself.
 *
 *  - /api/auth/**           public (login/register)
 *  - /actuator/**, /fallback/**, static UI   not under /api -> not filtered
 *  - /api/inventory/{reserve|confirm|release}  internal only -> always 403 at the edge
 *  - everything else under /api/**  requires a valid Bearer token
 */
@Component
public class JwtAuthGlobalFilter implements GlobalFilter, Ordered {

    public static final String ISSUER = "freshcart-user-service";
    private static final List<String> PUBLIC_PREFIXES = List.of("/api/auth/");
    private static final List<String> INTERNAL_PATHS =
            List.of("/api/inventory/reserve", "/api/inventory/confirm", "/api/inventory/release");

    private final SecretKey key;

    public JwtAuthGlobalFilter(@Value("${jwt.secret:FreshCartSuperSecretKeyForJwtSigningMustBeLongEnough123456}") String secret) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();

        if (HttpMethod.OPTIONS.equals(exchange.getRequest().getMethod()) || !path.startsWith("/api/")) {
            return chain.filter(exchange);
        }
        if (INTERNAL_PATHS.stream().anyMatch(path::startsWith)) {
            return reject(exchange, HttpStatus.FORBIDDEN, "This endpoint is internal to the platform");
        }
        if (PUBLIC_PREFIXES.stream().anyMatch(path::startsWith)) {
            return chain.filter(exchange);
        }

        String header = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            return reject(exchange, HttpStatus.UNAUTHORIZED, "Missing Authorization header: use 'Bearer <token>'");
        }
        try {
            Claims claims = Jwts.parserBuilder().requireIssuer(ISSUER).setSigningKey(key).build()
                    .parseClaimsJws(header.substring(7).trim()).getBody();
            if (claims.getSubject() == null || claims.get("role") == null) {
                return reject(exchange, HttpStatus.UNAUTHORIZED, "Invalid token: required claims are missing");
            }
        } catch (ExpiredJwtException e) {
            return reject(exchange, HttpStatus.UNAUTHORIZED, "Token has expired - please sign in again");
        } catch (JwtException | IllegalArgumentException e) {
            return reject(exchange, HttpStatus.UNAUTHORIZED, "Invalid token");
        }
        return chain.filter(exchange);
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        if (status == HttpStatus.UNAUTHORIZED) {
            response.getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        String json = "{\"timestamp\":\"" + Instant.now() + "\",\"status\":" + status.value()
                + ",\"reason\":\"" + status.getReasonPhrase() + "\",\"error\":\"" + message.replace("\"", "'")
                + "\",\"path\":\"" + exchange.getRequest().getURI().getPath().replace("\"", "") + "\"}";
        return response.writeWith(Mono.just(response.bufferFactory().wrap(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
