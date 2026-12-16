package com.example.orders.api;

import com.example.orders.domain.Order;
import com.example.orders.domain.OrderItem;
import com.example.orders.domain.OrderStatus;
import com.example.orders.service.OrderNotFoundException;
import com.example.orders.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderController.class)
class OrderControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private OrderService service;

    private final Order order = new Order(1, "Ana", List.of(new OrderItem("BOOK-1", 2, new BigDecimal("12.50"))),
            OrderStatus.NEW, Instant.parse("2026-01-01T10:00:00Z"));

    @Test
    void listsOrders() throws Exception {
        when(service.findAll()).thenReturn(List.of(order));
        mvc.perform(get("/api/orders")).andExpect(status().isOk()).andExpect(jsonPath("$[0].customer").value("Ana"));
    }

    @Test
    void getsOneOrder() throws Exception {
        when(service.findById(1)).thenReturn(order);
        mvc.perform(get("/api/orders/1")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NEW"));
    }

    @Test
    void unknownOrderIs404() throws Exception {
        when(service.findById(9)).thenThrow(new OrderNotFoundException(9));
        mvc.perform(get("/api/orders/9")).andExpect(status().isNotFound());
    }

    @Test
    void createsOrder() throws Exception {
        when(service.create(eq("Ana"), any())).thenReturn(order);
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customer\":\"Ana\",\"items\":[{\"sku\":\"BOOK-1\",\"quantity\":2,\"unitPrice\":12.5}]}"))
                .andExpect(status().isCreated());
    }

    @Test
    void rejectsInvalidOrder() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content("{\"customer\":\"\",\"items\":[]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void payingTwiceIs409() throws Exception {
        when(service.pay(1)).thenThrow(new IllegalStateException("Only NEW orders can be paid"));
        mvc.perform(post("/api/orders/1/pay")).andExpect(status().isConflict());
    }
}
