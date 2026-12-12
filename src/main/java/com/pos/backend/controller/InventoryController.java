package com.pos.backend.controller;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.pos.backend.entity.InventoryMovement;
import com.pos.backend.entity.Product;
import com.pos.backend.repository.InventoryMovementRepository;
import com.pos.backend.repository.ProductRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class InventoryController {

    private final ProductRepository productRepository;
    private final InventoryMovementRepository movementRepository;

    @GetMapping({"/inventory/movements", "/stock-movements"})
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getMovements(@RequestParam(required = false) Long productId) {
        List<InventoryMovement> movements = productId != null
            ? movementRepository.findByProductIdOrderByCreatedAtDesc(productId)
            : movementRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));

        return movements.stream()
            .map(m -> Map.<String, Object>of(
                "id", m.getId(),
                "productId", m.getProduct().getId(),
                "productName", m.getProduct().getName(),
                "movementType", m.getMovementType(),
                "quantityChange", m.getQuantityChange(),
                "stockAfter", m.getStockAfter(),
                "referenceCode", m.getReferenceCode() != null ? m.getReferenceCode() : "",
                "note", m.getNote() != null ? m.getNote() : "",
                "createdAt", m.getCreatedAt()
            ))
            .toList();
    }

    @PostMapping({"/inventory/adjust", "/stock-movements"})
    @Transactional
    public ResponseEntity<Product> adjustStock(@RequestBody StockAdjustRequest req) {
        Product product = productRepository.findById(req.productId())
            .orElseThrow(() -> new IllegalArgumentException("Product not found: " + req.productId()));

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

        movementRepository.save(InventoryMovement.builder()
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
