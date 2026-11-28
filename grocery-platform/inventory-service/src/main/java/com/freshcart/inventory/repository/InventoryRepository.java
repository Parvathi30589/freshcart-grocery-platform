package com.freshcart.inventory.repository;

import com.freshcart.inventory.model.Inventory;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface InventoryRepository extends JpaRepository<Inventory, Long> {
    Optional<Inventory> findByProductId(Long productId);

    /**
     * Row-level lock (SELECT ... FOR UPDATE in PostgreSQL). Two concurrent checkouts for the same
     * product are serialised by the database, so stock can never be oversold - this also works
     * across several inventory-service instances, unlike a Java "synchronized" block.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Inventory i where i.productId = :productId")
    Optional<Inventory> findByProductIdForUpdate(@Param("productId") Long productId);
}
