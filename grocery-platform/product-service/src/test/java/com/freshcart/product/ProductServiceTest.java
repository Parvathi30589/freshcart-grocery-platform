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
import static org.mockito.Mockito.when;

/**
 * Unit tests for ProductService CRUD operations.
 */
@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ProductService productService;

    @Test
    void findById_throwsWhenNotFound() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> productService.findById(99L));
    }

    @Test
    void create_savesAndReturnsProduct() {
        Product p = new Product();
        p.setName("Organic Bananas");
        p.setPrice(new BigDecimal("2.50"));
        p.setUnit("dozen");

        when(productRepository.save(any(Product.class))).thenAnswer(inv -> {
            Product arg = inv.getArgument(0);
            arg.setId(1L);
            return arg;
        });

        Product created = productService.create(p);
        assertEquals(1L, created.getId());
        assertEquals("Organic Bananas", created.getName());
    }

    @Test
    void findAll_returnsAllProducts() {
        when(productRepository.findAll()).thenReturn(List.of(new Product(), new Product()));
        assertEquals(2, productService.findAll().size());
    }
}
