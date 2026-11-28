package com.freshcart.order.client;

import com.freshcart.order.dto.ReserveStockRequestDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

/**
 * Feign client for inventory-service - load-balanced via Eureka, same as
 * ProductClient. Used to reserve, confirm, or release stock while
 * processing an order (Task: "Handle inventory updates during order
 * processing").
 */
@FeignClient(name = "inventory-service")
public interface InventoryClient {

    @PostMapping("/api/inventory/reserve")
    void reserve(@RequestBody ReserveStockRequestDto request, @RequestHeader("Authorization") String authorization);

    @PostMapping("/api/inventory/confirm")
    void confirm(@RequestBody ReserveStockRequestDto request, @RequestHeader("Authorization") String authorization);

    @PostMapping("/api/inventory/release")
    void release(@RequestBody ReserveStockRequestDto request, @RequestHeader("Authorization") String authorization);
}
