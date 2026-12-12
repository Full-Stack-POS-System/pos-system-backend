package com.pos.backend.repository;

import com.pos.backend.entity.Category;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    Optional<Category> findByNameIgnoreCase(String name);
    Optional<Category> findByShopIdAndNameIgnoreCase(Long shopId, String name);
    List<Category> findByShopIdOrderByIdAsc(Long shopId);
}
