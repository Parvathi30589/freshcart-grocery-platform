package com.freshcart.inventory.controller;

import com.freshcart.inventory.dto.ReserveStockRequest;
import com.freshcart.inventory.dto.StockUpdateRequest;
import com.freshcart.inventory.model.Inventory;
import com.freshcart.inventory.service.InventoryService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Inventory management + internal reserve/release endpoints called by
 * order-service during checkout (Task: "Handle inventory updates during
 * order processing").
 */
@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    @Autowired
    private InventoryService inventoryService;

    @GetMapping
    public ResponseEntity<List<Inventory>> getAll() {
        return ResponseEntity.ok(inventoryService.findAll());
    }

    @GetMapping("/product/{productId}")
    public ResponseEntity<Inventory> getByProduct(@PathVariable("productId") Long productId) {
        return ResponseEntity.ok(inventoryService.findByProductId(productId));
    }

    @PostMapping("/stock")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Inventory> setStock(@Valid @RequestBody StockUpdateRequest req) {
        Inventory updated = inventoryService.upsertStock(req.getProductId(), req.getQuantity(), req.getStoreLocation());
        return ResponseEntity.ok(updated);
    }

    /** INTERNAL: called by order-service with a service token (ROLE_SERVICE); customers get 403. */
    @PostMapping("/reserve")
    @PreAuthorize("hasAnyRole('SERVICE', 'ADMIN')")
    public ResponseEntity<?> reserve(@Valid @RequestBody ReserveStockRequest req) {
        boolean reserved = inventoryService.reserveStock(req.getProductId(), req.getQuantity());
        return ResponseEntity.ok(Map.of("reserved", reserved));
    }

    /** Called internally by order-service once an order is confirmed. */
    @PostMapping("/confirm")
    @PreAuthorize("hasAnyRole('SERVICE', 'ADMIN')")
    public ResponseEntity<?> confirm(@Valid @RequestBody ReserveStockRequest req) {
        inventoryService.confirmDeduction(req.getProductId(), req.getQuantity());
        return ResponseEntity.ok(Map.of("confirmed", true));
    }

    /** Called internally by order-service if an order fails/cancels after reservation. */
    @PostMapping("/release")
    @PreAuthorize("hasAnyRole('SERVICE', 'ADMIN')")
    public ResponseEntity<?> release(@Valid @RequestBody ReserveStockRequest req) {
        inventoryService.releaseStock(req.getProductId(), req.getQuantity());
        return ResponseEntity.ok(Map.of("released", true));
    }
}
