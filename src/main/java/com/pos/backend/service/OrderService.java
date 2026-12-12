package com.pos.backend.service;

import com.pos.backend.config.ShopContext;
import com.pos.backend.dto.CheckoutRequest;
import com.pos.backend.dto.CheckoutResponse;
import com.pos.backend.dto.OrderResponse;
import com.pos.backend.entity.*;
import com.pos.backend.repository.*;
import com.pos.backend.service.calculator.NbcExchangeRateService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final CustomerRepository customerRepository;
    private final EmployeeRepository employeeRepository;
    private final InventoryMovementRepository movementRepository;
    private final BakongService bakongService;
    private final NbcExchangeRateService exchangeRateService;
    private final ProductStockAlertService stockAlertService;

    @Transactional
    public CheckoutResponse createOrder(CheckoutRequest req) {
        Long shopId = ShopContext.getShopId();
        Customer customer = req.customerId() != null
            ? customerRepository.findById(req.customerId()).orElse(null)
            : null;
        Employee cashier = resolveCashier(req.cashierId());

        String orderNumber = "ORD-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"))
            + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        Order order = Order.builder()
            .shopId(shopId)
            .orderNumber(orderNumber)
            .customer(customer)
            .cashier(cashier)
            .paymentMethod(req.paymentMethod().toUpperCase())
            .paymentStatus("UNPAID")
            .status("PENDING")
            .build();

        BigDecimal subtotal = BigDecimal.ZERO;

        for (CheckoutRequest.CheckoutItemRequest itemReq : req.items()) {
            Product product = productRepository.findById(itemReq.productId())
                .filter(p -> shopId.equals(p.getShopId()))
                .orElseThrow(() -> new IllegalArgumentException("Product not found in this shop: " + itemReq.productId()));

            if (product.getStockQuantity() < itemReq.quantity()) {
                throw new IllegalStateException("Insufficient stock for product: " + product.getName());
            }

            BigDecimal lineTotal = product.getSellingPrice()
                .multiply(BigDecimal.valueOf(itemReq.quantity()))
                .setScale(2, RoundingMode.HALF_UP);

            OrderItem item = OrderItem.builder()
                .order(order)
                .product(product)
                .productName(product.getName())
                .quantity(itemReq.quantity())
                .unitPrice(product.getSellingPrice())
                .lineTotal(lineTotal)
                .build();

            order.getItems().add(item);
            subtotal = subtotal.add(lineTotal);
        }

        BigDecimal discount = req.discountAmount() != null ? req.discountAmount() : BigDecimal.ZERO;
        BigDecimal taxable = subtotal.subtract(discount).max(BigDecimal.ZERO);
        BigDecimal taxRate = req.taxRate() != null ? req.taxRate() : BigDecimal.ZERO;
        BigDecimal taxAmount = taxable.multiply(taxRate)
            .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal totalAmount = taxable.add(taxAmount).setScale(2, RoundingMode.HALF_UP);

        order.setSubtotal(subtotal);
        order.setDiscountAmount(discount);
        order.setTaxAmount(taxAmount);
        order.setTotalAmount(totalAmount);

        if ("QR".equalsIgnoreCase(req.paymentMethod())) {
            String qrCurrency = "KHR".equalsIgnoreCase(req.qrCurrency()) ? "KHR" : "USD";
            BigDecimal amountKhr = exchangeRateService.calculateKhrForBakong(totalAmount);
            BigDecimal khqrAmount = "KHR".equals(qrCurrency) ? amountKhr : totalAmount;

            BakongService.KhqrData khqr = bakongService.generateKhqr(orderNumber, totalAmount, qrCurrency, khqrAmount);
            order.setBakongQrPayload(khqr.qrPayload());
            order.setBakongMd5(khqr.md5());
            Order saved = orderRepository.save(order);
            return toResponse(saved, qrCurrency, amountKhr);
        }

        // Immediate completion for CASH or CARD
        Order saved = orderRepository.save(order);
        finalizePaidOrder(saved, null);
        return toResponse(saved, "USD", exchangeRateService.calculateKhrForBakong(totalAmount));
    }

    @Transactional
    public Order finalizePaidOrder(Order order, Map<String, Object> bakongData) {
        if (order.getId() != null) {
            order = orderRepository.findWithItemsById(order.getId()).orElse(order);
        }
        if ("COMPLETED".equals(order.getStatus())) {
            return order; // Idempotent guard
        }

        for (OrderItem item : order.getItems()) {
            Product product = item.getProduct();
            int oldStock = product.getStockQuantity() != null ? product.getStockQuantity() : 0;
            int updatedStock = oldStock - item.getQuantity();
            if (updatedStock < 0) {
                throw new IllegalStateException("Stock went negative for " + product.getName());
            }
            product.setStockQuantity(updatedStock);
            product.setUpdatedAt(LocalDateTime.now());
            Product savedProduct = productRepository.save(product);
            stockAlertService.checkAndPublishStockAlert(savedProduct, oldStock, updatedStock);

            movementRepository.save(InventoryMovement.builder()
                .shopId(order.getShopId())
                .product(product)
                .movementType("STOCK_OUT")
                .quantityChange(-item.getQuantity())
                .stockAfter(updatedStock)
                .referenceCode(order.getOrderNumber())
                .note("POS Sale")
                .build());
        }

        if (order.getCustomer() != null) {
            Customer customer = order.getCustomer();
            customer.setTotalSpending(customer.getTotalSpending().add(order.getTotalAmount()));
            customerRepository.save(customer);
        }

        if (bakongData != null && bakongData.get("data") instanceof Map<?, ?> dataMap) {
            Object hash = dataMap.get("hash");
            if (hash != null) {
                order.setBakongTxHash(String.valueOf(hash));
            }
        }

        order.setPaymentStatus("PAID");
        order.setStatus("COMPLETED");
        order.setCompletedAt(LocalDateTime.now());
        return orderRepository.save(order);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> findAllOrders() {
        return orderRepository.findAllByShopIdOrderByCreatedAtDesc(ShopContext.getShopId())
            .stream()
            .map(this::toOrderResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public Optional<OrderResponse> findOrderById(Long id) {
        return orderRepository.findWithItemsByIdAndShopId(id, ShopContext.getShopId())
            .map(this::toOrderResponse);
    }

    @Transactional
    public Optional<OrderResponse> updateOrderStatus(Long id, String targetStatus) {
        if (targetStatus == null || targetStatus.isBlank()) {
            return Optional.empty();
        }
        String normalized = targetStatus.trim().toUpperCase();
        return orderRepository.findWithItemsByIdAndShopId(id, ShopContext.getShopId()).map(order -> {
            order.setStatus(normalized);
            if ("REFUNDED".equals(normalized)) {
                order.setPaymentStatus("REFUNDED");
            } else if ("CANCELLED".equals(normalized) && !"PAID".equals(order.getPaymentStatus())) {
                order.setPaymentStatus("UNPAID");
            }
            return toOrderResponse(orderRepository.save(order));
        });
    }

    private OrderResponse toOrderResponse(Order o) {
        List<OrderResponse.OrderItemResponse> itemResponses = o.getItems().stream()
            .map(item -> new OrderResponse.OrderItemResponse(
                item.getProduct().getId(),
                item.getProductName(),
                item.getUnitPrice(),
                item.getQuantity()
            ))
            .toList();

        String cashierId = o.getCashier() != null ? "staff_" + o.getCashier().getId() : null;
        String cashierName = o.getCashier() != null ? o.getCashier().getFullName() : null;

        return new OrderResponse(
            o.getId(),
            o.getOrderNumber(),
            o.getTotalAmount(),
            o.getPaymentMethod(),
            o.getPaymentStatus(),
            o.getStatus(),
            cashierId,
            cashierName,
            cashierId,
            cashierName,
            o.getCreatedAt(),
            itemResponses
        );
    }

    private Employee resolveCashier(String rawCashierId) {
        if (rawCashierId == null || rawCashierId.isBlank()) {
            return null;
        }
        String digits = rawCashierId.trim().replaceFirst("^staff_", "");
        try {
            long id = Long.parseLong(digits);
            return employeeRepository.findById(id).orElse(null);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private CheckoutResponse toResponse(Order o, String qrCurrency, BigDecimal amountKhr) {
        String cashierId = o.getCashier() != null ? "staff_" + o.getCashier().getId() : null;
        String cashierName = o.getCashier() != null ? o.getCashier().getFullName() : null;
        NbcExchangeRateService.NbcRateSnapshot rate = exchangeRateService.getCurrentRate();

        return new CheckoutResponse(
            o.getId(),
            o.getOrderNumber(),
            o.getStatus(),
            o.getPaymentMethod(),
            o.getPaymentStatus(),
            o.getSubtotal(),
            o.getDiscountAmount(),
            o.getTaxAmount(),
            o.getTotalAmount(),
            amountKhr,
            qrCurrency,
            rate.sellRate(),
            rate.buyRate(),
            rate.sellRate(),
            o.getBakongQrPayload(),
            o.getBakongMd5(),
            cashierId,
            cashierName,
            o.getCreatedAt()
        );
    }
}
