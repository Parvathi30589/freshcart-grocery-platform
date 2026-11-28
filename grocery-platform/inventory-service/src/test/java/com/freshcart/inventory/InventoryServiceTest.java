package com.freshcart.inventory;

import com.freshcart.inventory.exception.InsufficientStockException;
import com.freshcart.inventory.exception.ResourceNotFoundException;
import com.freshcart.inventory.model.Inventory;
import com.freshcart.inventory.repository.InventoryRepository;
import com.freshcart.inventory.service.InventoryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Reserve / confirm / release stock lifecycle used during order processing,
 * plus stock administration and every validation / not-found path.
 */
@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private InventoryRepository inventoryRepository;

    @InjectMocks
    private InventoryService inventoryService;

    private Inventory inventory(long productId, int available, int reserved) {
        Inventory inv = new Inventory();
        inv.setProductId(productId);
        inv.setStoreLocation("Dark Store - Guntur");
        inv.setQuantityAvailable(available);
        inv.setQuantityReserved(reserved);
        return inv;
    }

    // ---------- reserve ----------
    @Test
    void reserveStock_throwsWhenInsufficient() {
        when(inventoryRepository.findByProductIdForUpdate(1L)).thenReturn(Optional.of(inventory(1L, 2, 0)));

        assertThrows(InsufficientStockException.class, () -> inventoryService.reserveStock(1L, 5));
        verify(inventoryRepository, never()).save(any());
    }

    @Test
    void reserveStock_movesQuantityFromAvailableToReserved() {
        Inventory inv = inventory(1L, 10, 0);
        when(inventoryRepository.findByProductIdForUpdate(1L)).thenReturn(Optional.of(inv));
        when(inventoryRepository.save(any(Inventory.class))).thenAnswer(i -> i.getArgument(0));

        assertTrue(inventoryService.reserveStock(1L, 4));
        assertEquals(6, inv.getQuantityAvailable());
        assertEquals(4, inv.getQuantityReserved());
    }

    @Test
    void reserveStock_exactlyAllAvailableIsAllowed() {
        Inventory inv = inventory(1L, 3, 0);
        when(inventoryRepository.findByProductIdForUpdate(1L)).thenReturn(Optional.of(inv));
        when(inventoryRepository.save(any(Inventory.class))).thenAnswer(i -> i.getArgument(0));

        inventoryService.reserveStock(1L, 3);

        assertEquals(0, inv.getQuantityAvailable());
        assertEquals(3, inv.getQuantityReserved());
    }

    @Test
    void reserveStock_unknownProduct_throwsNotFound() {
        when(inventoryRepository.findByProductIdForUpdate(99L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> inventoryService.reserveStock(99L, 1));
    }

    @Test
    void reserveStock_rejectsZeroOrNegativeQuantity() {
        assertThrows(IllegalArgumentException.class, () -> inventoryService.reserveStock(1L, 0));
        assertThrows(IllegalArgumentException.class, () -> inventoryService.reserveStock(1L, -3));
        verifyNoInteractions(inventoryRepository);
    }

    // ---------- confirm ----------
    @Test
    void confirmDeduction_permanentlyRemovesReservedStock() {
        Inventory inv = inventory(1L, 6, 4);
        when(inventoryRepository.findByProductIdForUpdate(1L)).thenReturn(Optional.of(inv));
        when(inventoryRepository.save(any(Inventory.class))).thenAnswer(i -> i.getArgument(0));

        inventoryService.confirmDeduction(1L, 4);

        assertEquals(6, inv.getQuantityAvailable());
        assertEquals(0, inv.getQuantityReserved());
    }

    @Test
    void confirmDeduction_neverGoesBelowZeroReserved() {
        Inventory inv = inventory(1L, 6, 1);
        when(inventoryRepository.findByProductIdForUpdate(1L)).thenReturn(Optional.of(inv));
        when(inventoryRepository.save(any(Inventory.class))).thenAnswer(i -> i.getArgument(0));

        inventoryService.confirmDeduction(1L, 5);

        assertEquals(0, inv.getQuantityReserved());
    }

    // ---------- release ----------
    @Test
    void releaseStock_restoresAvailableQuantity() {
        Inventory inv = inventory(1L, 6, 4);
        when(inventoryRepository.findByProductIdForUpdate(1L)).thenReturn(Optional.of(inv));
        when(inventoryRepository.save(any(Inventory.class))).thenAnswer(i -> i.getArgument(0));

        inventoryService.releaseStock(1L, 4);

        assertEquals(10, inv.getQuantityAvailable());
        assertEquals(0, inv.getQuantityReserved());
    }

    @Test
    void releaseStock_unknownProduct_throwsNotFound() {
        when(inventoryRepository.findByProductIdForUpdate(5L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> inventoryService.releaseStock(5L, 1));
    }

    // ---------- read ----------
    @Test
    void findByProductId_returnsRecord() {
        Inventory inv = inventory(1L, 5, 0);
        when(inventoryRepository.findByProductId(1L)).thenReturn(Optional.of(inv));
        assertSame(inv, inventoryService.findByProductId(1L));
    }

    @Test
    void findByProductId_throwsWhenMissing() {
        when(inventoryRepository.findByProductId(2L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> inventoryService.findByProductId(2L));
    }

    @Test
    void findAll_returnsEverything() {
        when(inventoryRepository.findAll()).thenReturn(List.of(inventory(1L, 1, 0), inventory(2L, 2, 0)));
        assertEquals(2, inventoryService.findAll().size());
    }

    // ---------- admin stock updates ----------
    @Test
    void upsertStock_createsNewRecord() {
        when(inventoryRepository.findByProductId(7L)).thenReturn(Optional.empty());
        when(inventoryRepository.save(any(Inventory.class))).thenAnswer(i -> i.getArgument(0));

        Inventory saved = inventoryService.upsertStock(7L, 50, "Dark Store - Tirupati");

        assertEquals(7L, saved.getProductId());
        assertEquals(50, saved.getQuantityAvailable());
        assertEquals("Dark Store - Tirupati", saved.getStoreLocation());
    }

    @Test
    void upsertStock_updatesExistingRecordKeepingLocationWhenNoneGiven() {
        Inventory existing = inventory(7L, 5, 2);
        when(inventoryRepository.findByProductId(7L)).thenReturn(Optional.of(existing));
        when(inventoryRepository.save(any(Inventory.class))).thenAnswer(i -> i.getArgument(0));

        ArgumentCaptor<Inventory> captor = ArgumentCaptor.forClass(Inventory.class);
        inventoryService.upsertStock(7L, 80, null);
        verify(inventoryRepository).save(captor.capture());

        assertEquals(80, captor.getValue().getQuantityAvailable());
        assertEquals("Dark Store - Guntur", captor.getValue().getStoreLocation());
    }

    @Test
    void upsertStock_rejectsNegativeQuantity() {
        assertThrows(IllegalArgumentException.class, () -> inventoryService.upsertStock(7L, -1, "X"));
    }

    @Test
    void upsertStock_newRecordWithoutLocation_isRejected() {
        when(inventoryRepository.findByProductId(8L)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> inventoryService.upsertStock(8L, 5, " "));
        verify(inventoryRepository, never()).save(any());
    }
}
