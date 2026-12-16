package com.example.orders.service;

import com.example.orders.domain.Order;
import com.example.orders.domain.OrderItem;
import com.example.orders.domain.OrderStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderServiceTest {

    private final OrderService service = new OrderService();

    @Test
    void createsNewOrderWithTotal() {
        Order order = service.create("Cleo", List.of(new OrderItem("PEN-2", 3, new BigDecimal("1.50"))));
        assertThat(order.status()).isEqualTo(OrderStatus.NEW);
        assertThat(order.total()).isEqualByComparingTo("4.50");
        assertThat(service.findById(order.id())).isEqualTo(order);
    }

    @Test
    void paysNewOrder() {
        Order order = service.create("Dev", List.of(new OrderItem("CUP-1", 1, BigDecimal.TEN)));
        assertThat(service.pay(order.id()).status()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void refusesToPayTwice() {
        Order order = service.create("Eve", List.of(new OrderItem("CUP-1", 1, BigDecimal.TEN)));
        service.pay(order.id());
        assertThatThrownBy(() -> service.pay(order.id())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void unknownOrderIsNotFound() {
        assertThatThrownBy(() -> service.findById(999)).isInstanceOf(OrderNotFoundException.class);
    }

    @Test
    void listsSeededOrders() {
        assertThat(service.findAll()).hasSizeGreaterThanOrEqualTo(2);
    }
}
