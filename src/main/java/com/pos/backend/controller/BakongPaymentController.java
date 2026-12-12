package com.pos.backend.controller;

import com.pos.backend.entity.Order;
import com.pos.backend.repository.OrderRepository;
import com.pos.backend.service.BakongService;
import com.pos.backend.service.OrderService;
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

    @PostMapping("/status/{orderId}")
    public ResponseEntity<Map<String, Object>> verifyOrderPayment(@PathVariable Long orderId) {
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));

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
