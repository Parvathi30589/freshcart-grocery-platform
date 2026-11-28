package com.freshcart.order;

import com.freshcart.common.security.CommonExceptionHandler;
import com.freshcart.order.controller.OrderController;
import com.freshcart.order.exception.GlobalExceptionHandler;
import com.freshcart.order.model.Order;
import com.freshcart.order.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Object-level authorisation: a customer may only read their own orders (no IDOR); admins may read all. */
class OrderControllerSecurityTest {

    private MockMvc mockMvc;
    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderService = mock(OrderService.class);
        OrderController controller = new OrderController();
        ReflectionTestUtils.setField(controller, "orderService", orderService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(), new CommonExceptionHandler())
                .build();

        Order order = new Order();
        order.setId(100L);
        order.setUserId(5L);
        when(orderService.getById(100L)).thenReturn(order);
    }

    private UsernamePasswordAuthenticationToken auth(String name, String role) {
        return new UsernamePasswordAuthenticationToken(name, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    @Test
    void owner_canReadOwnOrder() throws Exception {
        mockMvc.perform(get("/api/orders/100").requestAttr("userId", 5L).principal(auth("jaya", "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(100));
    }

    @Test
    void otherCustomer_isForbidden() throws Exception {
        mockMvc.perform(get("/api/orders/100").requestAttr("userId", 6L).principal(auth("mallory", "CUSTOMER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("You can only view your own orders"));
    }

    @Test
    void admin_canReadAnyOrder() throws Exception {
        mockMvc.perform(get("/api/orders/100").requestAttr("userId", 1L).principal(auth("admin1", "ADMIN")))
                .andExpect(status().isOk());
    }
}
