package com.pos.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderResponse(
    Long id,
    String orderNumber,
    BigDecimal totalAmount,
    String paymentMethod,
    String paymentStatus,
    String status,
    String cashierId,
    String cashierName,
    String staffId,
    String staffName,
    LocalDateTime createdAt,
    List<OrderItemResponse> items
) {
    public record OrderItemResponse(
        Long productId,
        String name,
        BigDecimal price,
        Integer quantity
    ) {}
}
