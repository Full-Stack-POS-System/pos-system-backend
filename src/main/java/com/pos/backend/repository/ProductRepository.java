package com.pos.backend.repository;

import com.pos.backend.entity.Product;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProductRepository extends JpaRepository<Product, Long> {
    Optional<Product> findBySku(String sku);
    Optional<Product> findByBarcode(String barcode);
    List<Product> findByNameContainingIgnoreCaseOrBarcodeContainingIgnoreCase(String name, String barcode);

    @Query("SELECT p FROM Product p WHERE p.stockQuantity <= p.minStockLevel AND p.active = true")
    List<Product> findLowStockProducts();
}
