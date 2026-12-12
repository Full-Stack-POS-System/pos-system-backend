package com.pos.backend.controller;

import com.pos.backend.config.ShopContext;
import com.pos.backend.entity.Product;
import com.pos.backend.repository.CategoryRepository;
import com.pos.backend.repository.ProductRepository;
import com.pos.backend.service.ProductStockAlertService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductStockAlertService stockAlertService;

    @GetMapping
    public List<Product> getAll(@RequestParam(required = false) String q) {
        Long shopId = ShopContext.getShopId();
        if (q != null && !q.isBlank()) {
            return productRepository.searchByShopId(shopId, q.trim());
        }
        return productRepository.findByShopId(shopId);
    }

    @GetMapping("/low-stock")
    public List<Product> getLowStock() {
        return productRepository.findLowStockProductsByShopId(ShopContext.getShopId());
    }

    @PostMapping
    public Product create(@RequestBody Product product) {
        Long shopId = ShopContext.getShopId();
        product.setShopId(shopId);
        if (product.getCategory() != null && product.getCategory().getId() != null) {
            categoryRepository.findById(product.getCategory().getId())
                .filter(c -> shopId.equals(c.getShopId()))
                .ifPresent(product::setCategory);
        }
        if (product.getSku() == null || product.getSku().isBlank()) {
            product.setSku("SKU-" + System.currentTimeMillis());
        }
        if (product.getSellingPrice() == null) {
            product.setSellingPrice(BigDecimal.ZERO);
        }
        if (product.getPurchasePrice() == null) {
            product.setPurchasePrice(product.getSellingPrice());
        }
        if (product.getStockQuantity() == null) {
            product.setStockQuantity(0);
        }
        if (product.getMinStockLevel() == null) {
            product.setMinStockLevel(0);
        }
        return productRepository.save(product);
    }

    @RequestMapping(value = "/{id}", method = {RequestMethod.PUT, RequestMethod.PATCH})
    public ResponseEntity<Product> update(@PathVariable Long id, @RequestBody Product updated) {
        Long shopId = ShopContext.getShopId();
        return productRepository.findById(id)
            .filter(existing -> shopId.equals(existing.getShopId()))
            .map(existing -> {
                if (updated.getSku() != null && !updated.getSku().isBlank()) {
                    existing.setSku(updated.getSku());
                }
                if (updated.getBarcode() != null) {
                    existing.setBarcode(updated.getBarcode());
                }
                if (updated.getName() != null && !updated.getName().isBlank()) {
                    existing.setName(updated.getName());
                }
                if (updated.getDescription() != null) {
                    existing.setDescription(updated.getDescription());
                }
                if (updated.getImageUrl() != null) {
                    existing.setImageUrl(updated.getImageUrl());
                }
                if (updated.getCategory() != null && updated.getCategory().getId() != null) {
                    categoryRepository.findById(updated.getCategory().getId())
                        .filter(c -> shopId.equals(c.getShopId()))
                        .ifPresent(existing::setCategory);
                }
                if (updated.getPurchasePrice() != null) {
                    existing.setPurchasePrice(updated.getPurchasePrice());
                }
                if (updated.getSellingPrice() != null) {
                    existing.setSellingPrice(updated.getSellingPrice());
                }
                int oldStock = existing.getStockQuantity() != null ? existing.getStockQuantity() : 0;
                if (updated.getStockQuantity() != null) {
                    existing.setStockQuantity(updated.getStockQuantity());
                }
                if (updated.getMinStockLevel() != null) {
                    existing.setMinStockLevel(updated.getMinStockLevel());
                }
                if (updated.getActive() != null) {
                    existing.setActive(updated.getActive());
                }
                existing.setUpdatedAt(LocalDateTime.now());
                Product saved = productRepository.save(existing);
                if (updated.getStockQuantity() != null) {
                    stockAlertService.checkAndPublishStockAlert(saved, oldStock, saved.getStockQuantity());
                }
                return ResponseEntity.ok(saved);
            })
            .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long shopId = ShopContext.getShopId();
        return productRepository.findById(id)
            .filter(existing -> shopId.equals(existing.getShopId()))
            .map(existing -> {
                productRepository.delete(existing);
                return ResponseEntity.noContent().<Void>build();
            })
            .orElse(ResponseEntity.notFound().build());
    }
}
