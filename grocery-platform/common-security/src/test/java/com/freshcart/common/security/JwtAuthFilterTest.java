package com.freshcart.common.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

/** The filter must authenticate good tokens and leave the context empty (with a reason) for bad ones. */
class JwtAuthFilterTest {

    private final JwtUtil jwtUtil = new JwtUtil();
    private final JwtAuthFilter filter = new JwtAuthFilter();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(filter, "jwtUtil", jwtUtil);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest requestWith(String authorization) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/products");
        if (authorization != null) request.addHeader("Authorization", authorization);
        return request;
    }

    @Test
    void validToken_setsAuthenticationRoleAndUserId() throws Exception {
        MockHttpServletRequest request = requestWith("Bearer " + jwtUtil.generateToken("admin1", "ADMIN", 7L));

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth);
        assertEquals("admin1", auth.getName());
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")));
        assertEquals(7L, request.getAttribute("userId"));
        assertNull(request.getAttribute(JwtAuthFilter.AUTH_ERROR_ATTR));
    }

    @Test
    void noAuthorizationHeader_leavesContextEmpty() throws Exception {
        MockHttpServletRequest request = requestWith(null);

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void nonBearerScheme_isIgnored() throws Exception {
        MockHttpServletRequest request = requestWith("Basic dXNlcjpwYXNz");

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void expiredToken_isNotAuthenticated_andReasonIsRecorded() throws Exception {
        MockHttpServletRequest request = requestWith("Bearer " + jwtUtil.generateToken("jaya", "CUSTOMER", 1L, -5000L));

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertTrue(request.getAttribute(JwtAuthFilter.AUTH_ERROR_ATTR).toString().toLowerCase().contains("expired"));
    }

    @Test
    void forgedToken_isNotAuthenticated_andReasonIsRecorded() throws Exception {
        MockHttpServletRequest request = requestWith("Bearer abc.def.ghi");

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals("Invalid token", request.getAttribute(JwtAuthFilter.AUTH_ERROR_ATTR));
    }

    @Test
    void filterChainAlwaysContinues() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(requestWith("Bearer garbage"), new MockHttpServletResponse(), chain);
        assertNotNull(chain.getRequest(), "filter must always pass the request on so the entry point can answer 401");
    }
}
