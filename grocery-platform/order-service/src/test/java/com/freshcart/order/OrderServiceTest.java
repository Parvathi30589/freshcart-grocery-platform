package com.freshcart.order;

import com.freshcart.order.client.InventoryClient;
import com.freshcart.order.dto.PlaceOrderRequest;
import com.freshcart.order.dto.ReserveStockRequestDto;
import com.freshcart.order.exception.OrderProcessingException;
import com.freshcart.order.model.Cart;
import com.freshcart.order.model.CartItem;
import com.freshcart.order.repository.OrderRepository;
import com.freshcart.order.service.CartService;
import com.freshcart.order.service.OrderService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Tests the order placement workflow, in particular that a failed inventory
 * reservation for one item causes previously reserved items to be released
 * (Task: "Handle inventory updates during order processing").
 */
@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private CartService cartService;

    @Mock
    private InventoryClient inventoryClient;

    @InjectMocks
    private OrderService orderService;

    private Cart cartWithTwoItems() {
        Cart cart = new Cart();
        cart.setUserId(1L);

        CartItem item1 = new CartItem();
        item1.setProductId(101L);
        item1.setProductName("Milk");
        item1.setUnitPrice(new BigDecimal("3.00"));
        item1.setQuantity(2);

        CartItem item2 = new CartItem();
        item2.setProductId(102L);
        item2.setProductName("Bread");
        item2.setUnitPrice(new BigDecimal("2.50"));
        item2.setQuantity(1);

        cart.setItems(List.of(item1, item2));
        return cart;
    }

    @Test
    void placeOrder_throwsWhenCartEmpty() {
        Cart emptyCart = new Cart();
        emptyCart.setUserId(1L);
        when(cartService.getOrCreateCart(1L)).thenReturn(emptyCart);

        PlaceOrderRequest req = new PlaceOrderRequest();
        req.setDeliveryAddress("123 Main St");

        assertThrows(OrderProcessingException.class,
                () -> orderService.placeOrder(1L, req, "Bearer token"));
    }

    @Test
    void placeOrder_releasesReservedStockWhenSecondItemFails() {
        Cart cart = cartWithTwoItems();
        when(cartService.getOrCreateCart(1L)).thenReturn(cart);

        // first item reserves fine, second item throws (e.g. insufficient stock)
        doNothing().when(inventoryClient).reserve(argThat(r -> r.getProductId().equals(101L)), any());
        doThrow(new RuntimeException("Insufficient stock"))
                .when(inventoryClient).reserve(argThat(r -> r.getProductId().equals(102L)), any());

        PlaceOrderRequest req = new PlaceOrderRequest();
        req.setDeliveryAddress("123 Main St");

        assertThrows(OrderProcessingException.class,
                () -> orderService.placeOrder(1L, req, "Bearer token"));

        // the first item's reservation must be released since the overall order failed
        verify(inventoryClient, times(1)).release(argThat(r -> r.getProductId().equals(101L)), any());
        verify(inventoryClient, never()).release(argThat(r -> r.getProductId().equals(102L)), any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeOrder_confirmsAllItemsAndSavesOrderOnSuccess() {
        Cart cart = cartWithTwoItems();
        when(cartService.getOrCreateCart(1L)).thenReturn(cart);
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PlaceOrderRequest req = new PlaceOrderRequest();
        req.setDeliveryAddress("123 Main St");

        var order = orderService.placeOrder(1L, req, "Bearer token");

        assertEquals(new BigDecimal("8.50"), order.getTotalAmount());
        verify(inventoryClient, times(2)).reserve(any(ReserveStockRequestDto.class), any());
        verify(inventoryClient, times(2)).confirm(any(ReserveStockRequestDto.class), any());
        verify(cartService).clearCart(cart);
    }
}
