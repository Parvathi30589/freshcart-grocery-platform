package com.freshcart.order.config;

import org.springframework.cloud.openfeign.support.SpringMvcContract;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import feign.Contract;

/**
 * Ensures Feign understands standard Spring MVC annotations (@GetMapping,
 * @RequestBody, etc.) on the client interfaces in client/.
 */
@Configuration
public class FeignClientConfig {
    @Bean
    public Contract feignContract() {
        return new SpringMvcContract();
    }
}
