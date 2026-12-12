package com.pos.backend.repository;

import com.pos.backend.entity.Order;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, Long> {
    Optional<Order> findByOrderNumber(String orderNumber);

    @EntityGraph(attributePaths = {"items", "items.product", "cashier"})
    List<Order> findAllByShopIdOrderByCreatedAtDesc(Long shopId);

    @EntityGraph(attributePaths = {"items", "items.product", "cashier"})
    Optional<Order> findWithItemsByIdAndShopId(Long id, Long shopId);

    @EntityGraph(attributePaths = {"items", "items.product", "cashier"})
    Optional<Order> findWithItemsById(Long id);
}
