package com.freshcart.common.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

/** Token generation + every way a token can be invalid (signature, expiry, issuer, format). */
class JwtUtilTest {

    private final JwtUtil jwtUtil = new JwtUtil();

    @Test
    void generatedToken_isValidAndCarriesClaims() {
        String token = jwtUtil.generateToken("jaya", "CUSTOMER", 42L);

        assertTrue(jwtUtil.isTokenValid(token));
        Claims claims = jwtUtil.validate(token);
        assertEquals("jaya", claims.getSubject());
        assertEquals("CUSTOMER", claims.get("role", String.class));
        assertEquals(JwtUtil.ISSUER, claims.getIssuer());
        assertEquals("jaya", jwtUtil.extractUsername(token));
        assertEquals("CUSTOMER", jwtUtil.extractRole(token));
        assertEquals(42L, jwtUtil.extractUserId(token));
    }

    @Test
    void expiredToken_isRejectedWithExpiredException() {
        String token = jwtUtil.generateToken("jaya", "CUSTOMER", 1L, -1000L);

        assertFalse(jwtUtil.isTokenValid(token));
        assertThrows(ExpiredJwtException.class, () -> jwtUtil.validate(token));
    }

    @Test
    void tamperedSignature_isRejected() {
        String token = jwtUtil.generateToken("jaya", "CUSTOMER", 1L);
        String forged = token.substring(0, token.lastIndexOf('.') + 1) + "forgedSignatureValue";

        assertFalse(jwtUtil.isTokenValid(forged));
        assertThrows(JwtException.class, () -> jwtUtil.validate(forged));
    }

    @Test
    void tamperedPayload_isRejected() {
        String token = jwtUtil.generateToken("jaya", "CUSTOMER", 1L);
        String[] parts = token.split("\\.");
        String adminPayload = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"sub\":\"jaya\",\"role\":\"ADMIN\",\"userId\":1,\"iss\":\"freshcart-user-service\"}"
                        .getBytes(StandardCharsets.UTF_8));
        String forged = parts[0] + "." + adminPayload + "." + parts[2];

        assertFalse(jwtUtil.isTokenValid(forged), "role escalation by editing the payload must fail");
    }

    @Test
    void tokenSignedWithOtherSecret_isRejected() {
        String foreign = Jwts.builder().setSubject("hacker").setIssuer(JwtUtil.ISSUER)
                .claim("role", "ADMIN").claim("userId", 1)
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor("AnotherCompletelyDifferentSecretKey_0123456789".getBytes(StandardCharsets.UTF_8)),
                        SignatureAlgorithm.HS256)
                .compact();

        assertFalse(jwtUtil.isTokenValid(foreign));
    }

    @Test
    void tokenWithWrongIssuer_isRejected() {
        String wrongIssuer = Jwts.builder().setSubject("jaya").setIssuer("someone-else")
                .claim("role", "CUSTOMER").claim("userId", 1)
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(JwtUtil.DEFAULT_SECRET.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256)
                .compact();

        assertFalse(jwtUtil.isTokenValid(wrongIssuer));
    }

    @Test
    void garbageAndEmptyTokens_areRejected() {
        assertFalse(jwtUtil.isTokenValid("not-a-jwt"));
        assertFalse(jwtUtil.isTokenValid(""));
        assertFalse(jwtUtil.isTokenValid("a.b.c"));
    }

    @Test
    void shortSecret_failsStartupValidation() {
        JwtUtil weak = new JwtUtil();
        ReflectionTestUtils.setField(weak, "secret", "too-short");
        assertThrows(IllegalStateException.class, weak::verifyConfiguration);
    }

    @Test
    void defaultSecret_passesStartupValidation() {
        assertDoesNotThrow(jwtUtil::verifyConfiguration);
    }
}
