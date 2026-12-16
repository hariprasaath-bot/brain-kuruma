package com.example.orders.api;

import com.example.orders.domain.OrderItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record CreateOrderRequest(@NotBlank String customer, @NotEmpty List<@Valid OrderItem> items) {
}
