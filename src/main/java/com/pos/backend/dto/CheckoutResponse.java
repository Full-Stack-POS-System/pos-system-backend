package com.pos.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CheckoutResponse(
    Long orderId,
    String orderNumber,
    String status,
    String paymentMethod,
    String paymentStatus,
    BigDecimal subtotal,
    BigDecimal discountAmount,
    BigDecimal taxAmount,
    BigDecimal totalAmount,
    BigDecimal amountKhr,
    String qrCurrency,
    BigDecimal exchangeRate,
    BigDecimal buyRate,
    BigDecimal sellRate,
    String bakongQrPayload,
    String bakongMd5,
    String cashierId,
    String cashierName,
    LocalDateTime createdAt
) {}
