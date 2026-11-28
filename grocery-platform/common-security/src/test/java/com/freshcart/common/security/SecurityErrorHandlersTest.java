package com.freshcart.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;

import static org.junit.jupiter.api.Assertions.*;

/** 401 / 403 must be structured JSON, not an empty body. */
class SecurityErrorHandlersTest {

    @Test
    void entryPoint_returns401JsonWithTokenReason() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/orders");
        request.setAttribute(JwtAuthFilter.AUTH_ERROR_ATTR, "Token has expired - please sign in again");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new RestAuthenticationEntryPoint().commence(request, response, null);

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentType().startsWith("application/json"));
        assertEquals("Bearer", response.getHeader("WWW-Authenticate"));
        assertTrue(response.getContentAsString().contains("Token has expired"));
        assertTrue(response.getContentAsString().contains("/api/orders"));
    }

    @Test
    void entryPoint_usesGenericMessageWhenNoTokenSent() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new RestAuthenticationEntryPoint().commence(new MockHttpServletRequest("GET", "/api/cart"), response, null);

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("Authentication required"));
    }

    @Test
    void accessDeniedHandler_returns403Json() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new RestAccessDeniedHandler().handle(new MockHttpServletRequest("POST", "/api/products"), response,
                new AccessDeniedException("nope"));

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("Access denied"));
    }

    @Test
    void apiErrors_bodyHasStandardFields() {
        var body = ApiErrors.body(404, "missing", "/x");
        assertEquals(404, body.get("status"));
        assertEquals("Not Found", body.get("reason"));
        assertEquals("missing", body.get("error"));
        assertEquals("/x", body.get("path"));
        assertNotNull(body.get("timestamp"));
    }
}
