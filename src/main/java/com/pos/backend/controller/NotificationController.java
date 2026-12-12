package com.pos.backend.controller;

import com.pos.backend.config.ShopContext;
import com.pos.backend.dto.ProductStockAlertEvent;
import com.pos.backend.service.ProductStockAlertService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/notifications/stock-alerts")
@RequiredArgsConstructor
public class NotificationController {

    private final ProductStockAlertService stockAlertService;

    @GetMapping
    public List<ProductStockAlertEvent> getStockAlerts() {
        return stockAlertService.getAlertsForShop(ShopContext.getShopId());
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamStockAlerts() {
        return stockAlertService.subscribe(ShopContext.getShopId());
    }

    @DeleteMapping("/{productId}")
    public ResponseEntity<Void> dismissAlert(@PathVariable Long productId) {
        stockAlertService.dismissAlert(ShopContext.getShopId(), productId);
        return ResponseEntity.noContent().build();
    }
}
