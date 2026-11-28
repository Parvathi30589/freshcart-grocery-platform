package com.freshcart.order.config;

import com.freshcart.common.security.JwtUtil;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Service-to-service security: calls to the internal inventory mutation endpoints
 * (/reserve, /confirm, /release) are re-signed with a short-lived ROLE_SERVICE token instead of
 * forwarding the customer's token. That way a customer can never call those endpoints directly.
 */
@Component
public class FeignAuthInterceptor implements RequestInterceptor {

    private static final long SERVICE_TOKEN_TTL_MS = 60_000L;

    @Autowired
    private JwtUtil jwtUtil;

    @Override
    public void apply(RequestTemplate template) {
        String url = template.url();
        if (url != null && url.startsWith("/api/inventory/")) {
            String token = jwtUtil.generateToken("order-service", "SERVICE", 0L, SERVICE_TOKEN_TTL_MS);
            template.removeHeader("Authorization");
            template.header("Authorization", "Bearer " + token);
        }
    }
}
