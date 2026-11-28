package com.freshcart.order.controller;

import com.freshcart.order.dto.AddToCartRequest;
import com.freshcart.order.model.Cart;
import com.freshcart.order.service.CartService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    @Autowired
    private CartService cartService;

    private Long currentUserId(HttpServletRequest request) {
        return (Long) request.getAttribute("userId");
    }

    private String authHeader(HttpServletRequest request) {
        return request.getHeader("Authorization");
    }

    @GetMapping
    public ResponseEntity<Cart> getCart(HttpServletRequest request) {
        return ResponseEntity.ok(cartService.getOrCreateCart(currentUserId(request)));
    }

    @PostMapping("/items")
    public ResponseEntity<Cart> addItem(@Valid @RequestBody AddToCartRequest req, HttpServletRequest request) {
        Cart updated = cartService.addItem(currentUserId(request), req, authHeader(request));
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/items/{productId}")
    public ResponseEntity<Cart> removeItem(@PathVariable("productId") Long productId, HttpServletRequest request) {
        return ResponseEntity.ok(cartService.removeItem(currentUserId(request), productId));
    }
}
