package com.freshcart.order.service;

import com.freshcart.order.client.ProductClient;
import com.freshcart.order.dto.AddToCartRequest;
import com.freshcart.order.dto.ProductDto;
import com.freshcart.order.model.Cart;
import com.freshcart.order.model.CartItem;
import com.freshcart.order.repository.CartRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cart workflow (Task: "Implement cart and order placement workflow" - the
 * cart half). Calls product-service (via the load-balanced ProductClient)
 * to snapshot the current name/price of each item added.
 */
@Service
public class CartService {

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private ProductClient productClient;

    @Transactional
    public Cart getOrCreateCart(Long userId) {
        return cartRepository.findByUserId(userId).orElseGet(() -> {
            Cart cart = new Cart();
            cart.setUserId(userId);
            return cartRepository.save(cart);
        });
    }

    @Transactional
    public Cart addItem(Long userId, AddToCartRequest req, String authHeader) {
        Cart cart = getOrCreateCart(userId);
        ProductDto product = productClient.getProduct(req.getProductId(), authHeader);

        cart.getItems().stream()
                .filter(item -> item.getProductId().equals(req.getProductId()))
                .findFirst()
                .ifPresentOrElse(
                        existing -> existing.setQuantity(existing.getQuantity() + req.getQuantity()),
                        () -> {
                            CartItem item = new CartItem();
                            item.setCart(cart);
                            item.setProductId(product.getId());
                            item.setProductName(product.getName());
                            item.setUnitPrice(product.getPrice());
                            item.setQuantity(req.getQuantity());
                            cart.getItems().add(item);
                        }
                );

        return cartRepository.save(cart);
    }

    @Transactional
    public Cart removeItem(Long userId, Long productId) {
        Cart cart = getOrCreateCart(userId);
        cart.getItems().removeIf(item -> item.getProductId().equals(productId));
        return cartRepository.save(cart);
    }

    @Transactional
    public void clearCart(Cart cart) {
        cart.getItems().clear();
        cartRepository.save(cart);
    }
}
