package com.pos.backend.repository;

import com.pos.backend.entity.InventoryMovement;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InventoryMovementRepository extends JpaRepository<InventoryMovement, Long> {
    List<InventoryMovement> findByShopIdOrderByCreatedAtDesc(Long shopId);
    List<InventoryMovement> findByShopIdAndProductIdOrderByCreatedAtDesc(Long shopId, Long productId);
}
