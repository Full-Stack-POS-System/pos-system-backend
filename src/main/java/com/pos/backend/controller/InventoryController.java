package com.pos.backend.controller;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.pos.backend.config.ShopContext;
import com.pos.backend.entity.InventoryMovement;
import com.pos.backend.entity.Product;
import com.pos.backend.repository.InventoryMovementRepository;
import com.pos.backend.repository.ProductRepository;
import com.pos.backend.service.ProductStockAlertService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class InventoryController {

    private final ProductRepository productRepository;
    private final InventoryMovementRepository movementRepository;
    private final ProductStockAlertService stockAlertService;

    @GetMapping({"/inventory/movements", "/stock-movements"})
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getMovements(@RequestParam(required = false) Long productId) {
        Long shopId = ShopContext.getShopId();
        List<InventoryMovement> movements = productId != null
            ? movementRepository.findByShopIdAndProductIdOrderByCreatedAtDesc(shopId, productId)
            : movementRepository.findByShopIdOrderByCreatedAtDesc(shopId);

        return movements.stream()
            .map(m -> {
                String rawType = m.getMovementType() != null ? m.getMovementType() : "ADJUSTMENT";
                String uiType = switch (rawType) {
                    case "STOCK_IN" -> "IN";
                    case "STOCK_OUT" -> "OUT";
                    default -> rawType;
                };
                return Map.<String, Object>ofEntries(
                    Map.entry("id", m.getId()),
                    Map.entry("productId", String.valueOf(m.getProduct().getId())),
                    Map.entry("productName", m.getProduct().getName()),
                    Map.entry("type", uiType),
                    Map.entry("movementType", rawType),
                    Map.entry("quantity", m.getQuantityChange()),
                    Map.entry("quantityChange", m.getQuantityChange()),
                    Map.entry("stockAfter", m.getStockAfter()),
                    Map.entry("referenceCode", m.getReferenceCode() != null ? m.getReferenceCode() : ""),
                    Map.entry("note", m.getNote() != null ? m.getNote() : ""),
                    Map.entry("createdAt", m.getCreatedAt())
                );
            })
            .toList();
    }

    @PostMapping({"/inventory/adjust", "/stock-movements"})
    @Transactional
    public ResponseEntity<Product> adjustStock(@RequestBody StockAdjustRequest req) {
        Long shopId = ShopContext.getShopId();
        Product product = productRepository.findById(req.productId())
            .filter(p -> shopId.equals(p.getShopId()))
            .orElseThrow(() -> new IllegalArgumentException("Product not found in this shop: " + req.productId()));

        int oldStock = product.getStockQuantity() != null ? product.getStockQuantity() : 0;
        int inputVal = req.quantityChange() != null ? req.quantityChange() : 0;
        String type = req.movementType() != null && !req.movementType().isBlank()
            ? req.movementType().toUpperCase()
            : "ADJUSTMENT";

        int newStock;
        if ("STOCK_IN".equals(type)) {
            newStock = Math.max(0, oldStock + inputVal);
        } else if ("STOCK_OUT".equals(type)) {
            newStock = Math.max(0, oldStock - Math.abs(inputVal));
        } else {
            newStock = Math.max(0, inputVal);
        }
        int change = newStock - oldStock;

        product.setStockQuantity(newStock);
        product.setUpdatedAt(LocalDateTime.now());
        Product saved = productRepository.save(product);
        stockAlertService.checkAndPublishStockAlert(saved, oldStock, newStock);

        movementRepository.save(InventoryMovement.builder()
            .shopId(shopId)
            .product(saved)
            .movementType(type)
            .quantityChange(change)
            .stockAfter(newStock)
            .note(req.note() != null ? req.note() : "Manual adjustment")
            .build());

        return ResponseEntity.ok(saved);
    }

    public record StockAdjustRequest(
        Long productId,
        @JsonAlias({"quantity", "stock", "stockQuantity", "newStock", "delta"}) Integer quantityChange,
        @JsonAlias({"type"}) String movementType,
        String note
    ) {}
}
