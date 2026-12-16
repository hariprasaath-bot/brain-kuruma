package com.example.orders.service;

import com.example.orders.domain.Order;
import com.example.orders.domain.OrderItem;
import com.example.orders.domain.OrderStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** In-memory order store; good enough for the demo. */
@Service
public class OrderService {

    private final Map<Long, Order> orders = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();

    public OrderService() {
        create("Ana", List.of(new OrderItem("BOOK-1", 2, new java.math.BigDecimal("12.50"))));
        Order paid = create("Ben", List.of(new OrderItem("MUG-7", 1, new java.math.BigDecimal("8.00"))));
        orders.put(paid.id(), paid.withStatus(OrderStatus.PAID));
    }

    public List<Order> findAll() {
        return orders.values().stream().sorted(Comparator.comparingLong(Order::id)).toList();
    }

    public Order findById(long id) {
        Order order = orders.get(id);
        if (order == null) {
            throw new OrderNotFoundException(id);
        }
        return order;
    }

    public Order create(String customer, List<OrderItem> items) {
        long id = ids.incrementAndGet();
        Order order = new Order(id, customer, List.copyOf(items), OrderStatus.NEW, Instant.now());
        orders.put(id, order);
        return order;
    }

    public Order pay(long id) {
        Order order = findById(id);
        if (order.status() != OrderStatus.NEW) {
            throw new IllegalStateException("Only NEW orders can be paid, order " + id + " is " + order.status());
        }
        Order paid = order.withStatus(OrderStatus.PAID);
        orders.put(id, paid);
        return paid;
    }
}
