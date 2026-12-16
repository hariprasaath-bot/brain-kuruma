package com.example.orders.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record Order(
        long id,
        String customer,
        List<OrderItem> items,
        OrderStatus status,
        Instant createdAt) {

    public BigDecimal total() {
        return items.stream().map(OrderItem::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public Order withStatus(OrderStatus newStatus) {
        return new Order(id, customer, items, newStatus, createdAt);
    }
}
