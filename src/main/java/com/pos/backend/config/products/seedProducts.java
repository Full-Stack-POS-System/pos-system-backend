package com.pos.backend.config.products;

import com.pos.backend.entity.Category;
import com.pos.backend.entity.Product;
import com.pos.backend.repository.CategoryRepository;
import com.pos.backend.repository.ProductRepository;
import com.pos.backend.service.MinioStorageService;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class seedProducts implements CommandLineRunner {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final MinioStorageService minioStorageService;

    @Override
    @Transactional
    public void run(String... args) {
        seedForShop(1L);
    }

    @Transactional
    public void seedForShop(Long shopId) {
        if (shopId == null) return;
        Category espresso = upsertCategory(shopId, "Espresso & Coffee", "Hot and iced Starbucks espresso classics");
        Category frappuccino = upsertCategory(shopId, "Frappuccino", "Blended Starbucks coffee and creme beverages");
        Category tea = upsertCategory(shopId, "Tea & Refreshers", "Matcha, chai, and Starbucks Refreshers");
        Category bakery = upsertCategory(shopId, "Bakery & Pastry", "Freshly baked croissants, muffins, and snacks");

        List<SeedItem> items = List.of(
            new SeedItem("SBX-001", "885000100001", "Caffè Americano", "Rich espresso shots topped with hot water", espresso, "1.60", "3.75", 100, 10),
            new SeedItem("SBX-002", "885000100002", "Caffè Latte", "Dark, rich espresso balanced with steamed milk", espresso, "2.10", "4.75", 100, 10),
            new SeedItem("SBX-003", "885000100003", "Cappuccino", "Espresso under a smoothed and stretched layer of thick milk foam", espresso, "2.10", "4.75", 90, 10),
            new SeedItem("SBX-004", "885000100004", "Caramel Macchiato", "Freshly steamed milk with vanilla-flavored syrup, espresso, and caramel drizzle", espresso, "2.45", "5.45", 85, 10),
            new SeedItem("SBX-005", "885000100005", "White Chocolate Mocha", "Espresso meets white chocolate sauce and steamed milk", espresso, "2.55", "5.65", 80, 10),
            new SeedItem("SBX-006", "885000100006", "Iced Brown Sugar Oatmilk Shaken Espresso", "Starbucks Blonde espresso shaken with brown sugar and cinnamon, topped with oatmilk", espresso, "2.70", "5.95", 75, 10),
            new SeedItem("SBX-007", "885000100007", "Vanilla Sweet Cream Cold Brew", "Slow-steeped cold brew topped with house-made vanilla sweet cream", espresso, "2.25", "4.95", 90, 10),
            new SeedItem("SBX-008", "885000100008", "Flat White", "Smooth ristretto shots of espresso with steamed whole milk", espresso, "2.35", "5.25", 70, 10),
            new SeedItem("SBX-009", "885000100009", "Caramel Ribbon Crunch Frappuccino", "Buttery caramel syrup blended with coffee, milk, ice, and caramel crunch", frappuccino, "2.75", "5.95", 65, 8),
            new SeedItem("SBX-010", "885000100010", "Java Chip Frappuccino", "Mocha sauce and Frappuccino chips blended with coffee, milk, and ice", frappuccino, "2.65", "5.75", 65, 8),
            new SeedItem("SBX-011", "885000100011", "Matcha Green Tea Latte", "Smooth and creamy matcha sweetened just right and served with steamed milk", tea, "2.45", "5.45", 80, 10),
            new SeedItem("SBX-012", "885000100012", "Chai Tea Latte", "Black tea infused with cinnamon, clove, and other warming spices", tea, "2.20", "4.95", 80, 10),
            new SeedItem("SBX-013", "885000100013", "Strawberry Açaí Refresher", "Sweet strawberry flavors accented by passion fruit and açaí notes", tea, "2.20", "4.95", 95, 10),
            new SeedItem("SBX-014", "885000100014", "Pink Drink", "Strawberry Açaí Refresher combined with creamy coconut milk", tea, "2.35", "5.25", 90, 10),
            new SeedItem("SBX-015", "885000100015", "Butter Croissant", "Flaky, golden-brown croissant made with real butter", bakery, "1.65", "3.75", 50, 8),
            new SeedItem("SBX-016", "885000100016", "Blueberry Muffin", "Soft muffin bursting with sweet blueberries and a streusel topping", bakery, "1.60", "3.65", 50, 8)
        );

        for (SeedItem item : items) {
            String imageUrl = uploadSeedImageToMinio(item.sku().toLowerCase() + ".jpg");
            productRepository.findByShopIdAndSku(shopId, item.sku())
                .ifPresentOrElse(
                    existing -> {
                        if (existing.getImageUrl() == null || existing.getImageUrl().isBlank()
                            || (imageUrl.startsWith("/storage/") && existing.getImageUrl().startsWith("/products/"))) {
                            existing.setImageUrl(imageUrl);
                            existing.setUpdatedAt(LocalDateTime.now());
                            productRepository.save(existing);
                        }
                    },
                    () -> productRepository.save(Product.builder()
                        .shopId(shopId)
                        .sku(item.sku())
                        .barcode(item.barcode())
                        .name(item.name())
                        .description(item.description())
                        .imageUrl(imageUrl)
                        .category(item.category())
                        .purchasePrice(new BigDecimal(item.cost()))
                        .sellingPrice(new BigDecimal(item.price()))
                        .stockQuantity(item.stock())
                        .minStockLevel(item.minStock())
                        .active(true)
                        .createdAt(LocalDateTime.now())
                        .updatedAt(LocalDateTime.now())
                        .build())
                );
        }
    }

    private String uploadSeedImageToMinio(String filename) {
        String fallbackUrl = "/products/" + filename;
        ClassPathResource resource = new ClassPathResource("seed/products/" + filename);
        if (!resource.exists()) {
            return fallbackUrl;
        }
        try (InputStream is = resource.getInputStream()) {
            long size = resource.contentLength();
            String minioUrl = minioStorageService.uploadObject(filename, is, size, "image/jpeg");
            return minioUrl != null ? minioUrl : fallbackUrl;
        } catch (Exception ex) {
            log.warn("Could not seed image {} to MinIO, using frontend public fallback: {}", filename, ex.getMessage());
            return fallbackUrl;
        }
    }

    private Category upsertCategory(Long shopId, String name, String description) {
        return categoryRepository.findByShopIdAndNameIgnoreCase(shopId, name)
            .orElseGet(() -> categoryRepository.save(Category.builder()
                .shopId(shopId)
                .name(name)
                .description(description)
                .createdAt(LocalDateTime.now())
                .build()));
    }

    private record SeedItem(
        String sku,
        String barcode,
        String name,
        String description,
        Category category,
        String cost,
        String price,
        int stock,
        int minStock
    ) {}
}
