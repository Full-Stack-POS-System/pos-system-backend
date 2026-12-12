package com.pos.backend.repository;

import com.pos.backend.entity.Shop;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShopRepository extends JpaRepository<Shop, Long> {
    Optional<Shop> findByOwnerMeakeaUserId(String ownerMeakeaUserId);
}
