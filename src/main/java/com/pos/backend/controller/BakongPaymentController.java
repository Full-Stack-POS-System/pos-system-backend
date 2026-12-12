package com.pos.backend.controller;

import com.pos.backend.config.ShopContext;
import com.pos.backend.entity.Order;
import com.pos.backend.repository.OrderRepository;
import com.pos.backend.service.BakongService;
import com.pos.backend.service.OrderService;
import com.pos.backend.service.calculator.NbcExchangeRateService;

import java.math.BigDecimal;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payments/bakong")
@RequiredArgsConstructor
public class BakongPaymentController {

    private final BakongService bakongService;
    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final NbcExchangeRateService exchangeRateService;

    @GetMapping("/exchange-rate")
    public NbcExchangeRateService.NbcRateSnapshot getExchangeRate() {
        return exchangeRateService.getCurrentRate();
    }

    @PostMapping("/exchange-rate/refresh")
    public NbcExchangeRateService.NbcRateSnapshot refreshExchangeRate() {
        return exchangeRateService.refreshDailyRate();
    }

    @GetMapping("/calculate")
    public NbcExchangeRateService.CalculationResult calculatePrice(
        @RequestParam BigDecimal amount,
        @RequestParam(defaultValue = "USD") String from,
        @RequestParam(defaultValue = "KHR") String to,
        @RequestParam(required = false) String rateType
    ) {
        return exchangeRateService.calculate(amount, from, to, rateType);
    }

    @PostMapping("/calculate")
    public NbcExchangeRateService.CalculationResult calculatePricePost(@RequestBody Map<String, Object> body) {
        BigDecimal amount = body.get("amount") != null
            ? new BigDecimal(String.valueOf(body.get("amount")))
            : BigDecimal.ZERO;
        String from = body.get("from") != null ? String.valueOf(body.get("from")) : "USD";
        String to = body.get("to") != null ? String.valueOf(body.get("to")) : "KHR";
        String rateType = body.get("rateType") != null ? String.valueOf(body.get("rateType")) : null;
        return exchangeRateService.calculate(amount, from, to, rateType);
    }

    @PostMapping("/status/{orderId}")
    public ResponseEntity<Map<String, Object>> verifyOrderPayment(@PathVariable Long orderId) {
        Long shopId = ShopContext.getShopId();
        Order order = orderRepository.findById(orderId)
            .filter(o -> shopId.equals(o.getShopId()))
            .orElseThrow(() -> new IllegalArgumentException("Order not found in this shop: " + orderId));

        if ("COMPLETED".equals(order.getStatus())) {
            return ResponseEntity.ok(Map.of(
                "orderId", order.getId(),
                "orderNumber", order.getOrderNumber(),
                "paid", true,
                "status", order.getStatus()
            ));
        }

        if (order.getBakongMd5() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Order does not have a Bakong KHQR MD5"));
        }

        Map<String, Object> bakongResponse = bakongService.checkTransactionByMd5(order.getBakongMd5());
        Object responseCode = bakongResponse != null ? bakongResponse.get("responseCode") : null;
        boolean paid = Integer.valueOf(0).equals(responseCode) || "0".equals(String.valueOf(responseCode));

        if (paid) {
            order = orderService.finalizePaidOrder(order, bakongResponse);
        }

        return ResponseEntity.ok(Map.of(
            "orderId", order.getId(),
            "orderNumber", order.getOrderNumber(),
            "paid", paid,
            "status", order.getStatus(),
            "bakongResponse", bakongResponse != null ? bakongResponse : Map.of()
        ));
    }
}
