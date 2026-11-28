package com.freshcart.inventory.service;

import com.freshcart.inventory.exception.InsufficientStockException;
import com.freshcart.inventory.exception.ResourceNotFoundException;
import com.freshcart.inventory.model.Inventory;
import com.freshcart.inventory.repository.InventoryRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Handles stock updates during order processing (Task: "Handle inventory
 * updates during order processing"). Reservation happens when a cart is
 * checked out; it's confirmed (deducted) once the order is placed, or
 * released back to available stock if the order fails/cancels.
 */
@Service
public class InventoryService {

    @Autowired
    private InventoryRepository inventoryRepository;

    public List<Inventory> findAll() {
        return inventoryRepository.findAll();
    }

    public Inventory findByProductId(Long productId) {
        return inventoryRepository.findByProductId(productId)
                .orElseThrow(() -> new ResourceNotFoundException("No inventory record for product: " + productId));
    }

    @Transactional
    public Inventory upsertStock(Long productId, int quantity, String storeLocation) {
        if (quantity < 0) {
            throw new IllegalArgumentException("Stock quantity cannot be negative");
        }
        Inventory inv = inventoryRepository.findByProductId(productId).orElseGet(() -> {
            if (storeLocation == null || storeLocation.isBlank()) {
                throw new IllegalArgumentException("storeLocation is required when creating a new inventory record");
            }
            Inventory newInv = new Inventory();
            newInv.setProductId(productId);
            newInv.setQuantityAvailable(0);
            return newInv;
        });
        inv.setQuantityAvailable(quantity);
        if (storeLocation != null) inv.setStoreLocation(storeLocation);
        return inventoryRepository.save(inv);
    }

    /**
     * Called by order-service (via Feign, load-balanced through Eureka) when a
     * customer checks out. Moves stock from "available" to "reserved" so two
     * concurrent orders can't oversell the same units.
     */
    @Transactional
    public boolean reserveStock(Long productId, int quantity) {
        requirePositive(quantity);
        Inventory inv = lockByProductId(productId);
        if (inv.getQuantityAvailable() < quantity) {
            throw new InsufficientStockException(
                "Insufficient stock for product " + productId + ". Available: " + inv.getQuantityAvailable() + ", requested: " + quantity);
        }
        inv.setQuantityAvailable(inv.getQuantityAvailable() - quantity);
        inv.setQuantityReserved(inv.getQuantityReserved() + quantity);
        inventoryRepository.save(inv);
        return true;
    }

    /** Called once an order is confirmed - permanently removes reserved stock. */
    @Transactional
    public void confirmDeduction(Long productId, int quantity) {
        requirePositive(quantity);
        Inventory inv = lockByProductId(productId);
        int newReserved = Math.max(0, inv.getQuantityReserved() - quantity);
        inv.setQuantityReserved(newReserved);
        inventoryRepository.save(inv);
    }

    /** Called if an order fails or is cancelled after reservation - restores stock. */
    @Transactional
    public void releaseStock(Long productId, int quantity) {
        requirePositive(quantity);
        Inventory inv = lockByProductId(productId);
        inv.setQuantityReserved(Math.max(0, inv.getQuantityReserved() - quantity));
        inv.setQuantityAvailable(inv.getQuantityAvailable() + quantity);
        inventoryRepository.save(inv);
    }

    private Inventory lockByProductId(Long productId) {
        return inventoryRepository.findByProductIdForUpdate(productId)
                .orElseThrow(() -> new ResourceNotFoundException("No inventory record for product: " + productId));
    }

    private static void requirePositive(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero");
        }
    }
}
