package com.freshcart.order;

import com.freshcart.order.client.ProductClient;
import com.freshcart.order.dto.AddToCartRequest;
import com.freshcart.order.dto.ProductDto;
import com.freshcart.order.model.Cart;
import com.freshcart.order.model.CartItem;
import com.freshcart.order.repository.CartRepository;
import com.freshcart.order.service.CartService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Cart workflow: create-on-demand, add (new + existing line), remove, clear, downstream failure. */
@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRepository cartRepository;

    @Mock
    private ProductClient productClient;

    @InjectMocks
    private CartService cartService;

    private ProductDto product(long id, String name, String price) {
        ProductDto p = new ProductDto();
        p.setId(id);
        p.setName(name);
        p.setPrice(new BigDecimal(price));
        return p;
    }

    private AddToCartRequest add(long productId, int qty) {
        AddToCartRequest r = new AddToCartRequest();
        r.setProductId(productId);
        r.setQuantity(qty);
        return r;
    }

    private Cart emptyCart(long userId) {
        Cart c = new Cart();
        c.setUserId(userId);
        c.setItems(new ArrayList<>());
        return c;
    }

    @Test
    void getOrCreateCart_createsCartForNewUser() {
        when(cartRepository.findByUserId(1L)).thenReturn(Optional.empty());
        when(cartRepository.save(any(Cart.class))).thenAnswer(i -> i.getArgument(0));

        Cart cart = cartService.getOrCreateCart(1L);

        assertEquals(1L, cart.getUserId());
        assertTrue(cart.getItems().isEmpty());
    }

    @Test
    void getOrCreateCart_returnsExistingCart() {
        Cart existing = emptyCart(1L);
        when(cartRepository.findByUserId(1L)).thenReturn(Optional.of(existing));

        assertSame(existing, cartService.getOrCreateCart(1L));
        verify(cartRepository, never()).save(any());
    }

    @Test
    void addItem_newProduct_snapshotsNameAndPrice() {
        Cart cart = emptyCart(1L);
        when(cartRepository.findByUserId(1L)).thenReturn(Optional.of(cart));
        when(productClient.getProduct(eq(10L), any())).thenReturn(product(10L, "Milk", "3.00"));
        when(cartRepository.save(any(Cart.class))).thenAnswer(i -> i.getArgument(0));

        Cart updated = cartService.addItem(1L, add(10L, 2), "Bearer t");

        assertEquals(1, updated.getItems().size());
        CartItem line = updated.getItems().get(0);
        assertEquals("Milk", line.getProductName());
        assertEquals(new BigDecimal("3.00"), line.getUnitPrice());
        assertEquals(2, line.getQuantity());
    }

    @Test
    void addItem_sameProductTwice_incrementsQuantityInsteadOfDuplicating() {
        Cart cart = emptyCart(1L);
        when(cartRepository.findByUserId(1L)).thenReturn(Optional.of(cart));
        when(productClient.getProduct(eq(10L), any())).thenReturn(product(10L, "Milk", "3.00"));
        when(cartRepository.save(any(Cart.class))).thenAnswer(i -> i.getArgument(0));

        cartService.addItem(1L, add(10L, 2), "Bearer t");
        Cart updated = cartService.addItem(1L, add(10L, 3), "Bearer t");

        assertEquals(1, updated.getItems().size());
        assertEquals(5, updated.getItems().get(0).getQuantity());
    }

    @Test
    void addItem_productServiceFailure_isPropagatedAndCartNotSaved() {
        when(cartRepository.findByUserId(1L)).thenReturn(Optional.of(emptyCart(1L)));
        when(productClient.getProduct(eq(404L), any())).thenThrow(new RuntimeException("product-service down"));

        assertThrows(RuntimeException.class, () -> cartService.addItem(1L, add(404L, 1), "Bearer t"));
        verify(cartRepository, never()).save(any());
    }

    @Test
    void removeItem_removesOnlyMatchingLine() {
        Cart cart = emptyCart(1L);
        CartItem a = new CartItem(); a.setProductId(1L); a.setQuantity(1);
        CartItem b = new CartItem(); b.setProductId(2L); b.setQuantity(1);
        cart.getItems().add(a);
        cart.getItems().add(b);
        when(cartRepository.findByUserId(1L)).thenReturn(Optional.of(cart));
        when(cartRepository.save(any(Cart.class))).thenAnswer(i -> i.getArgument(0));

        Cart updated = cartService.removeItem(1L, 1L);

        assertEquals(1, updated.getItems().size());
        assertEquals(2L, updated.getItems().get(0).getProductId());
    }

    @Test
    void clearCart_emptiesAllItems() {
        Cart cart = emptyCart(1L);
        CartItem a = new CartItem(); a.setProductId(1L);
        cart.getItems().add(a);
        when(cartRepository.save(any(Cart.class))).thenAnswer(i -> i.getArgument(0));

        cartService.clearCart(cart);

        assertTrue(cart.getItems().isEmpty());
        verify(cartRepository).save(cart);
    }
}
