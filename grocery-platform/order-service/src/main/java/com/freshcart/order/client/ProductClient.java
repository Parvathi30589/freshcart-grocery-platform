package com.freshcart.order.client;

import com.freshcart.order.dto.ProductDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

/**
 * Feign client for product-service. "name = product-service" is resolved
 * through Eureka service discovery, and Spring Cloud LoadBalancer picks one
 * of the available product-service instances (Task: "Implement load
 * balancing for services").
 */
@FeignClient(name = "product-service")
public interface ProductClient {

    @GetMapping("/api/products/{id}")
    ProductDto getProduct(@PathVariable("id") Long id, @RequestHeader("Authorization") String authorization);
}
