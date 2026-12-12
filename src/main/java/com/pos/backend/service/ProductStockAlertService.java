package com.pos.backend.service;

import com.pos.backend.config.KafkaTopicConfig;
import com.pos.backend.dto.ProductStockAlertEvent;
import com.pos.backend.entity.Product;
import com.pos.backend.repository.ProductRepository;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductStockAlertService {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ProductRepository productRepository;

    @Value("${spring.kafka.listener.auto-startup:true}")
    private boolean kafkaEnabled;

    // shopId -> (productId -> latest alert event)
    private final Map<Long, Map<Long, ProductStockAlertEvent>> activeAlertsByShop = new ConcurrentHashMap<>();
    // shopId -> SSE emitters for live frontend bell updates
    private final Map<Long, List<SseEmitter>> emittersByShop = new ConcurrentHashMap<>();

    /**
     * Publishes an alert to Kafka topic "product-stock" ONLY when stock reaches 10
     * and re-alerts when stock reaches 5.
     */
    public void checkAndPublishStockAlert(Product product, int oldStock, int newStock) {
        if (product == null || product.getId() == null) {
            return;
        }
        Long shopId = product.getShopId() != null ? product.getShopId() : 1L;

        // Restocked above 10 -> clear any previous alert so it can alert again at 10 & 5
        if (newStock > 10) {
            Map<Long, ProductStockAlertEvent> shopAlerts = activeAlertsByShop.get(shopId);
            if (shopAlerts != null) {
                shopAlerts.remove(product.getId());
            }
            return;
        }

        Integer threshold = null;
        if (newStock == 5 || (oldStock > 5 && newStock < 5)) {
            threshold = 5;
        } else if (newStock == 10 || (oldStock > 10 && newStock < 10)) {
            threshold = 10;
        }

        if (threshold == null) {
            return;
        }

        ProductStockAlertEvent event = new ProductStockAlertEvent(
            shopId,
            product.getId(),
            product.getName(),
            product.getSku(),
            newStock,
            threshold,
            LocalDateTime.now()
        );

        // Update local store & notify SSE clients immediately so HTTP requests never block
        handleAlertEvent(event);

        if (kafkaEnabled) {
            final Long targetShopId = shopId;
            final Long targetProductId = product.getId();
            CompletableFuture.runAsync(() -> {
                try {
                    kafkaTemplate.send(
                        KafkaTopicConfig.PRODUCT_STOCK_TOPIC,
                        targetShopId + ":" + targetProductId,
                        event
                    );
                    log.info("Published stock alert to Kafka topic '{}': {} (stock={}, threshold={})",
                        KafkaTopicConfig.PRODUCT_STOCK_TOPIC, event.productName(), event.stockQuantity(), event.threshold());
                } catch (Exception ex) {
                    log.warn("Kafka publish failed (alert already delivered locally): {}", ex.getMessage());
                }
            });
        }
    }

    @KafkaListener(
        topics = KafkaTopicConfig.PRODUCT_STOCK_TOPIC,
        groupId = "pos-product-stock-group"
    )
    public void onProductStockEvent(ProductStockAlertEvent event) {
        if (event == null || event.productId() == null) {
            return;
        }
        log.info("Consumed stock alert from Kafka '{}': {} (stock={}, threshold={})",
            KafkaTopicConfig.PRODUCT_STOCK_TOPIC, event.productName(), event.stockQuantity(), event.threshold());
        handleAlertEvent(event);
    }

    private void handleAlertEvent(ProductStockAlertEvent event) {
        Long shopId = event.shopId() != null ? event.shopId() : 1L;
        activeAlertsByShop
            .computeIfAbsent(shopId, k -> new ConcurrentHashMap<>())
            .put(event.productId(), event);

        List<SseEmitter> emitters = emittersByShop.get(shopId);
        if (emitters != null) {
            for (SseEmitter emitter : emitters) {
                try {
                    emitter.send(SseEmitter.event().name("stock-alert").data(event));
                } catch (IOException e) {
                    emitters.remove(emitter);
                }
            }
        }
    }

    public List<ProductStockAlertEvent> getAlertsForShop(Long shopId) {
        Map<Long, ProductStockAlertEvent> shopAlerts = activeAlertsByShop.computeIfAbsent(shopId, id -> {
            Map<Long, ProductStockAlertEvent> initial = new ConcurrentHashMap<>();
            // Seed initial alerts for products currently sitting at 10 or 5
            for (Product p : productRepository.findByShopId(id)) {
                int qty = p.getStockQuantity() != null ? p.getStockQuantity() : 0;
                if (qty <= 10) {
                    int threshold = qty <= 5 ? 5 : 10;
                    initial.put(p.getId(), new ProductStockAlertEvent(
                        id, p.getId(), p.getName(), p.getSku(), qty, threshold, LocalDateTime.now()
                    ));
                }
            }
            return initial;
        });

        return shopAlerts.values().stream()
            .sorted(Comparator.comparing(ProductStockAlertEvent::occurredAt).reversed())
            .toList();
    }

    public void dismissAlert(Long shopId, Long productId) {
        Map<Long, ProductStockAlertEvent> shopAlerts = activeAlertsByShop.get(shopId);
        if (shopAlerts != null) {
            shopAlerts.remove(productId);
        }
    }

    public SseEmitter subscribe(Long shopId) {
        SseEmitter emitter = new SseEmitter(0L);
        List<SseEmitter> list = emittersByShop.computeIfAbsent(shopId, k -> new CopyOnWriteArrayList<>());
        list.add(emitter);
        emitter.onCompletion(() -> list.remove(emitter));
        emitter.onTimeout(() -> list.remove(emitter));
        emitter.onError(e -> list.remove(emitter));
        return emitter;
    }
}
