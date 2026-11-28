package com.freshcart.order.service;

import com.freshcart.order.client.InventoryClient;
import com.freshcart.order.dto.PlaceOrderRequest;
import com.freshcart.order.dto.ReserveStockRequestDto;
import com.freshcart.order.exception.OrderProcessingException;
import com.freshcart.order.exception.ResourceNotFoundException;
import com.freshcart.order.model.*;
import com.freshcart.order.repository.OrderRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Order placement workflow (Task: "Implement cart and order placement
 * workflow" - the checkout half). For every cart line item this:
 *   1. Reserves stock in inventory-service (fails fast, oversell-safe)
 *   2. Builds the Order + OrderItem rows and totals the amount
 *   3. Confirms the reservation (permanent deduction) once all items reserved
 *   4. On any failure, releases whatever was already reserved so stock isn't
 *      stuck in limbo (Task: "Handle inventory updates during order processing")
 */
@Service
public class OrderService {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private CartService cartService;

    @Autowired
    private InventoryClient inventoryClient;

    @Transactional
    public Order placeOrder(Long userId, PlaceOrderRequest req, String authHeader) {
        Cart cart = cartService.getOrCreateCart(userId);
        if (cart.getItems().isEmpty()) {
            throw new OrderProcessingException("Cannot place an order with an empty cart");
        }

        List<CartItem> cartItems = new ArrayList<>(cart.getItems());
        List<CartItem> reservedSoFar = new ArrayList<>();

        try {
            // Step 1: reserve stock for every line item; if any fails, roll back the rest
            for (CartItem item : cartItems) {
                inventoryClient.reserve(new ReserveStockRequestDto(item.getProductId(), item.getQuantity()), authHeader);
                reservedSoFar.add(item);
            }

            // Step 2: build the order
            Order order = new Order();
            order.setUserId(userId);
            order.setDeliveryAddress(req.getDeliveryAddress());
            order.setStatus(OrderStatus.PLACED);

            BigDecimal total = BigDecimal.ZERO;
            for (CartItem ci : cartItems) {
                OrderItem oi = new OrderItem();
                oi.setOrder(order);
                oi.setProductId(ci.getProductId());
                oi.setProductName(ci.getProductName());
                oi.setUnitPrice(ci.getUnitPrice());
                oi.setQuantity(ci.getQuantity());
                order.getItems().add(oi);
                total = total.add(ci.getUnitPrice().multiply(BigDecimal.valueOf(ci.getQuantity())));
            }
            order.setTotalAmount(total);
            Order saved = orderRepository.save(order);

            // Step 3: confirm (permanently deduct) all reservations now that the order exists
            for (CartItem item : cartItems) {
                inventoryClient.confirm(new ReserveStockRequestDto(item.getProductId(), item.getQuantity()), authHeader);
            }
            saved.setStatus(OrderStatus.CONFIRMED);
            saved = orderRepository.save(saved);

            // Step 4: clear the cart now that checkout succeeded
            cartService.clearCart(cart);

            return saved;

        } catch (Exception ex) {
            // Roll back any stock we already reserved before the failure
            for (CartItem item : reservedSoFar) {
                try {
                    inventoryClient.release(new ReserveStockRequestDto(item.getProductId(), item.getQuantity()), authHeader);
                } catch (Exception releaseEx) {
                    // best-effort release; log in a real deployment
                }
            }
            throw new OrderProcessingException("Order could not be placed: " + ex.getMessage(), ex);
        }
    }

    public List<Order> getOrdersForUser(Long userId) {
        return orderRepository.findByUserId(userId);
    }

    public Order getById(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
    }

    @Transactional
    public Order updateStatus(Long id, OrderStatus status) {
        Order order = getById(id);
        order.setStatus(status);
        return orderRepository.save(order);
    }
}
