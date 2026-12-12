package com.pos.backend.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;

public record CheckoutRequest(
    Long customerId,
    @JsonAlias({"staffId", "employeeId"}) String cashierId,
    @NotEmpty @Valid List<CheckoutItemRequest> items,
    BigDecimal discountAmount,
    BigDecimal taxRate,
    @NotBlank String paymentMethod, // CASH, CARD, QR
    String qrCurrency // Optional: USD (default) or KHR (auto-calculated via NBC rate)
) {
    public record CheckoutItemRequest(
        @NotNull Long productId,
        @NotNull @Min(1) Integer quantity
    ) {}
}
