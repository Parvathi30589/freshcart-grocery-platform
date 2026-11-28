package com.freshcart.order;

import com.freshcart.order.client.InventoryClient;
import com.freshcart.order.dto.PlaceOrderRequest;
import com.freshcart.order.dto.ReserveStockRequestDto;
import com.freshcart.order.exception.OrderProcessingException;
import com.freshcart.order.exception.ResourceNotFoundException;
import com.freshcart.order.model.Cart;
import com.freshcart.order.model.CartItem;
import com.freshcart.order.model.Order;
import com.freshcart.order.model.OrderStatus;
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
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Additional checkout, lookup and status-update scenarios. */
@ExtendWith(MockitoExtension.class)
class OrderServiceExtraTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private CartService cartService;

    @Mock
    private InventoryClient inventoryClient;

    @InjectMocks
    private OrderService orderService;

    private PlaceOrderRequest address() {
        PlaceOrderRequest r = new PlaceOrderRequest();
        r.setDeliveryAddress("12 Riverside Rd");
        return r;
    }

    private Cart cartWithOneItem() {
        Cart cart = new Cart();
        cart.setUserId(1L);
        CartItem item = new CartItem();
        item.setProductId(101L);
        item.setProductName("Milk");
        item.setUnitPrice(new BigDecimal("3.00"));
        item.setQuantity(4);
        cart.setItems(List.of(item));
        return cart;
    }

    @Test
    void placeOrder_totalsAmountAndEndsConfirmed() {
        when(cartService.getOrCreateCart(1L)).thenReturn(cartWithOneItem());
        when(orderRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        Order order = orderService.placeOrder(1L, address(), "Bearer t");

        assertEquals(new BigDecimal("12.00"), order.getTotalAmount());
        assertEquals(OrderStatus.CONFIRMED, order.getStatus());
        assertEquals(1, order.getItems().size());
        assertEquals("12 Riverside Rd", order.getDeliveryAddress());
    }

    @Test
    void placeOrder_inventoryDown_failsCleanlyAndNothingIsSaved() {
        when(cartService.getOrCreateCart(1L)).thenReturn(cartWithOneItem());
        doThrow(new RuntimeException("inventory-service unavailable"))
                .when(inventoryClient).reserve(any(ReserveStockRequestDto.class), any());

        OrderProcessingException ex = assertThrows(OrderProcessingException.class,
                () -> orderService.placeOrder(1L, address(), "Bearer t"));

        assertTrue(ex.getMessage().contains("Order could not be placed"));
        verify(orderRepository, never()).save(any());
        verify(cartService, never()).clearCart(any());
    }

    @Test
    void placeOrder_doesNotClearCartWhenCheckoutFails() {
        Cart cart = cartWithOneItem();
        when(cartService.getOrCreateCart(1L)).thenReturn(cart);
        doThrow(new RuntimeException("Insufficient stock"))
                .when(inventoryClient).reserve(any(ReserveStockRequestDto.class), any());

        assertThrows(OrderProcessingException.class, () -> orderService.placeOrder(1L, address(), "Bearer t"));

        verify(cartService, never()).clearCart(cart);
    }

    @Test
    void getOrdersForUser_returnsOnlyThatUsersOrders() {
        Order o = new Order();
        o.setUserId(1L);
        when(orderRepository.findByUserId(1L)).thenReturn(List.of(o));

        assertEquals(1, orderService.getOrdersForUser(1L).size());
        verify(orderRepository).findByUserId(1L);
    }

    @Test
    void getById_throwsWhenMissing() {
        when(orderRepository.findById(77L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> orderService.getById(77L));
    }

    @Test
    void updateStatus_changesAndPersistsStatus() {
        Order o = new Order();
        o.setStatus(OrderStatus.CONFIRMED);
        when(orderRepository.findById(5L)).thenReturn(Optional.of(o));
        when(orderRepository.save(any(Order.class))).thenAnswer(i -> i.getArgument(0));

        Order updated = orderService.updateStatus(5L, OrderStatus.OUT_FOR_DELIVERY);

        assertEquals(OrderStatus.OUT_FOR_DELIVERY, updated.getStatus());
    }

    @Test
    void updateStatus_unknownOrder_throwsNotFound() {
        when(orderRepository.findById(5L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> orderService.updateStatus(5L, OrderStatus.DELIVERED));
        verify(orderRepository, never()).save(any());
    }
}
