package com.pos.backend.repository;

import com.pos.backend.entity.Product;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {
    Optional<Product> findBySku(String sku);
    Optional<Product> findByShopIdAndSku(Long shopId, String sku);
    Optional<Product> findByBarcode(String barcode);

    @EntityGraph(attributePaths = {"category"})
    List<Product> findByShopId(Long shopId);

    @EntityGraph(attributePaths = {"category"})
    @Query("SELECT p FROM Product p WHERE p.shopId = :shopId AND (LOWER(p.name) LIKE LOWER(CONCAT('%', :q, '%')) OR LOWER(COALESCE(p.barcode, '')) LIKE LOWER(CONCAT('%', :q, '%')))")
    List<Product> searchByShopId(@Param("shopId") Long shopId, @Param("q") String q);

    @EntityGraph(attributePaths = {"category"})
    @Query("SELECT p FROM Product p WHERE p.shopId = :shopId AND p.stockQuantity <= p.minStockLevel AND p.active = true")
    List<Product> findLowStockProductsByShopId(@Param("shopId") Long shopId);
}
