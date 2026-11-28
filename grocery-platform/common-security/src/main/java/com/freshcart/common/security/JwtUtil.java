package com.freshcart.common.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Shared JWT utility used by user-service to ISSUE tokens and by every other
 * resource service (product, inventory, order) to VALIDATE tokens on
 * incoming requests. All services must share the same jwt.secret value
 * (served centrally by the Config Server).
 *
 * Validation checks: HS256 signature, expiry, and issuer.
 */
@Component
public class JwtUtil {

    public static final String ISSUER = "freshcart-user-service";
    public static final String DEFAULT_SECRET = "FreshCartSuperSecretKeyForJwtSigningMustBeLongEnough123456";

    @Value("${jwt.secret:" + DEFAULT_SECRET + "}")
    private String secret = DEFAULT_SECRET;

    @Value("${jwt.expiration-ms:86400000}")
    private long expirationMs = 86_400_000L;

    @PostConstruct
    void verifyConfiguration() {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("jwt.secret must be at least 32 bytes long for HS256");
        }
    }

    private SecretKey signingKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(String username, String role, Long userId) {
        return generateToken(username, role, userId, expirationMs);
    }

    public String generateToken(String username, String role, Long userId, long ttlMs) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", role);
        claims.put("userId", userId);
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .setClaims(claims)
                .setSubject(username)
                .setIssuer(ISSUER)
                .setIssuedAt(new Date(now))
                .setExpiration(new Date(now + ttlMs))
                .signWith(signingKey(), SignatureAlgorithm.HS256)
                .compact();
    }

    /**
     * Fully validates the token (signature, expiry, issuer) and returns its claims.
     * @throws io.jsonwebtoken.ExpiredJwtException when expired
     * @throws JwtException for any other problem (bad signature, malformed, wrong issuer ...)
     */
    public Claims validate(String token) {
        return Jwts.parserBuilder()
                .requireIssuer(ISSUER)
                .setSigningKey(signingKey())
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    public boolean isTokenValid(String token) {
        try {
            validate(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    public String extractUsername(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public String extractRole(String token) {
        return validate(token).get("role", String.class);
    }

    public Long extractUserId(String token) {
        Object v = validate(token).get("userId");
        return v == null ? null : Long.valueOf(v.toString());
    }

    private <T> T extractClaim(String token, Function<Claims, T> resolver) {
        return resolver.apply(validate(token));
    }

    public static List<String> authorityRoles() {
        return List.of("ROLE_ADMIN", "ROLE_CUSTOMER", "ROLE_SERVICE");
    }
}
