package com.freshcart.order;

import com.freshcart.common.security.JwtUtil;
import com.freshcart.order.config.FeignAuthInterceptor;
import feign.RequestTemplate;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

/** Internal inventory calls must carry a ROLE_SERVICE token, never the customer's own token. */
class FeignAuthInterceptorTest {

    private final JwtUtil jwtUtil = new JwtUtil();
    private final FeignAuthInterceptor interceptor = new FeignAuthInterceptor();

    FeignAuthInterceptorTest() {
        ReflectionTestUtils.setField(interceptor, "jwtUtil", jwtUtil);
    }

    @Test
    void inventoryCalls_areResignedWithServiceToken() {
        RequestTemplate template = new RequestTemplate();
        template.uri("/api/inventory/reserve");
        template.header("Authorization", "Bearer customer-token");

        interceptor.apply(template);

        String header = template.headers().get("Authorization").iterator().next();
        assertTrue(header.startsWith("Bearer "));
        assertNotEquals("Bearer customer-token", header);
        assertEquals(1, template.headers().get("Authorization").size());
        Claims claims = jwtUtil.validate(header.substring(7));
        assertEquals("SERVICE", claims.get("role", String.class));
        assertEquals("order-service", claims.getSubject());
    }

    @Test
    void productCalls_keepTheCustomersOwnToken() {
        RequestTemplate template = new RequestTemplate();
        template.uri("/api/products/5");
        template.header("Authorization", "Bearer customer-token");

        interceptor.apply(template);

        assertEquals("Bearer customer-token", template.headers().get("Authorization").iterator().next());
    }
}
