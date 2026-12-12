package com.pos.backend.controller;

import com.pos.backend.config.ShopContext;
import com.pos.backend.entity.Category;
import com.pos.backend.repository.CategoryRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryRepository categoryRepository;

    @GetMapping
    public List<Category> getAll() {
        return categoryRepository.findByShopIdOrderByIdAsc(ShopContext.getShopId());
    }

    @PostMapping
    public Category create(@RequestBody Category category) {
        category.setShopId(ShopContext.getShopId());
        return categoryRepository.save(category);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Category> update(@PathVariable Long id, @RequestBody Category updated) {
        Long shopId = ShopContext.getShopId();
        return categoryRepository.findById(id)
            .filter(existing -> shopId.equals(existing.getShopId()))
            .map(existing -> {
                if (updated.getName() != null && !updated.getName().isBlank()) {
                    existing.setName(updated.getName());
                }
                if (updated.getDescription() != null) {
                    existing.setDescription(updated.getDescription());
                }
                return ResponseEntity.ok(categoryRepository.save(existing));
            })
            .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long shopId = ShopContext.getShopId();
        return categoryRepository.findById(id)
            .filter(existing -> shopId.equals(existing.getShopId()))
            .map(existing -> {
                categoryRepository.delete(existing);
                return ResponseEntity.noContent().<Void>build();
            })
            .orElse(ResponseEntity.notFound().build());
    }
}
