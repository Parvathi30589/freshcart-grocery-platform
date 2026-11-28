package com.freshcart.common.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** 401 JSON for missing / expired / invalid tokens (instead of Spring's default empty 403). */
@Component
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        Object reason = request.getAttribute(JwtAuthFilter.AUTH_ERROR_ATTR);
        String message = reason != null ? reason.toString()
                : "Authentication required: send 'Authorization: Bearer <token>'";
        response.setHeader("WWW-Authenticate", "Bearer");
        ApiErrors.write(response, HttpServletResponse.SC_UNAUTHORIZED, message, request.getRequestURI());
    }
}
