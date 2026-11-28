package com.freshcart.order.controller;

import com.freshcart.order.dto.PlaceOrderRequest;
import com.freshcart.order.model.Order;
import com.freshcart.order.model.OrderStatus;
import com.freshcart.order.service.OrderService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Order placement + tracking (Task: "Implement cart and order placement
 * workflow"). placeOrder() orchestrates the multi-service checkout.
 */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    @Autowired
    private OrderService orderService;

    private Long currentUserId(HttpServletRequest request) {
        return (Long) request.getAttribute("userId");
    }

    private String authHeader(HttpServletRequest request) {
        return request.getHeader("Authorization");
    }

    @PostMapping
    public ResponseEntity<Order> placeOrder(@Valid @RequestBody PlaceOrderRequest req, HttpServletRequest request) {
        Order order = orderService.placeOrder(currentUserId(request), req, authHeader(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(order);
    }

    @GetMapping
    public ResponseEntity<List<Order>> myOrders(HttpServletRequest request) {
        return ResponseEntity.ok(orderService.getOrdersForUser(currentUserId(request)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Order> getById(@PathVariable("id") Long id, HttpServletRequest request,
                                         Authentication authentication) {
        Order order = orderService.getById(id);
        boolean admin = authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        if (!admin && !order.getUserId().equals(currentUserId(request))) {
            throw new AccessDeniedException("You can only view your own orders");
        }
        return ResponseEntity.ok(order);
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Order> updateStatus(@PathVariable("id") Long id, @RequestParam("status") OrderStatus status) {
        return ResponseEntity.ok(orderService.updateStatus(id, status));
    }
}
