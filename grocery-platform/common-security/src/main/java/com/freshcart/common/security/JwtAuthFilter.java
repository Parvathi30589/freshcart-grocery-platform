package com.freshcart.common.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Validates the JWT issued by user-service on every incoming request to a
 * protected resource service. Populates the Spring Security context with the
 * username + role so @PreAuthorize / hasRole checks work downstream.
 *
 * If a token is present but bad (expired, tampered, wrong issuer, no role/userId claim),
 * the reason is stored in a request attribute so {@link RestAuthenticationEntryPoint}
 * can answer with a precise 401 JSON message.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    public static final String AUTH_ERROR_ATTR = "freshcart.auth.error";

    @Autowired
    private JwtUtil jwtUtil;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7).trim();
            try {
                Claims claims = jwtUtil.validate(token);
                String role = claims.get("role", String.class);
                Object rawUserId = claims.get("userId");
                if (role == null || role.isBlank() || rawUserId == null || claims.getSubject() == null) {
                    request.setAttribute(AUTH_ERROR_ATTR, "Invalid token: required claims are missing");
                } else if (SecurityContextHolder.getContext().getAuthentication() == null) {
                    var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role));
                    var authToken = new UsernamePasswordAuthenticationToken(claims.getSubject(), null, authorities);
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                    request.setAttribute("userId", Long.valueOf(rawUserId.toString()));
                }
            } catch (ExpiredJwtException ex) {
                request.setAttribute(AUTH_ERROR_ATTR, "Token has expired - please sign in again");
            } catch (JwtException | IllegalArgumentException ex) {
                request.setAttribute(AUTH_ERROR_ATTR, "Invalid token");
            }
        }

        filterChain.doFilter(request, response);
    }
}
