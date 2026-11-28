package com.freshcart.product;

import com.freshcart.product.exception.ResourceNotFoundException;
import com.freshcart.product.model.Product;
import com.freshcart.product.repository.ProductRepository;
import com.freshcart.product.service.ProductService;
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

/** Update / delete / search paths and the "client cannot choose the id" rule. */
@ExtendWith(MockitoExtension.class)
class ProductServiceCrudTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ProductService productService;

    private Product product(String name) {
        Product p = new Product();
        p.setName(name);
        p.setPrice(new BigDecimal("1.00"));
        return p;
    }

    @Test
    void create_ignoresClientSuppliedId() {
        Product p = product("Milk");
        p.setId(999L);
        when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));

        Product saved = productService.create(p);

        assertNull(saved.getId(), "a client must not be able to overwrite an existing row by sending an id");
    }

    @Test
    void update_copiesAllFields() {
        Product existing = product("Old");
        existing.setId(5L);
        when(productRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(productRepository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));

        Product incoming = product("New");
        incoming.setCategory("dairy");
        incoming.setPrice(new BigDecimal("9.99"));
        incoming.setPerishable(true);

        Product updated = productService.update(5L, incoming);

        assertEquals("New", updated.getName());
        assertEquals("dairy", updated.getCategory());
        assertEquals(new BigDecimal("9.99"), updated.getPrice());
        assertTrue(updated.isPerishable());
        assertEquals(5L, updated.getId());
    }

    @Test
    void update_throwsWhenMissing() {
        when(productRepository.findById(6L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> productService.update(6L, product("x")));
        verify(productRepository, never()).save(any());
    }

    @Test
    void delete_removesExistingProduct() {
        Product existing = product("Bread");
        when(productRepository.findById(1L)).thenReturn(Optional.of(existing));

        productService.delete(1L);

        verify(productRepository).delete(existing);
    }

    @Test
    void delete_throwsWhenMissing() {
        when(productRepository.findById(2L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> productService.delete(2L));
        verify(productRepository, never()).delete(any());
    }

    @Test
    void findById_returnsProduct() {
        Product p = product("Eggs");
        when(productRepository.findById(3L)).thenReturn(Optional.of(p));
        assertSame(p, productService.findById(3L));
    }

    @Test
    void findByCategory_andSearch_delegateToRepository() {
        when(productRepository.findByCategoryIgnoreCase("dairy")).thenReturn(List.of(product("Milk")));
        when(productRepository.findByNameContainingIgnoreCase("ban")).thenReturn(List.of(product("Banana")));

        assertEquals(1, productService.findByCategory("dairy").size());
        assertEquals("Banana", productService.search("ban").get(0).getName());
    }
}
