package com.pos.backend.service;

import com.pos.backend.config.MeakeaProperties;
import com.pos.backend.config.products.seedProducts;
import com.pos.backend.entity.Employee;
import com.pos.backend.entity.Shop;
import com.pos.backend.repository.CategoryRepository;
import com.pos.backend.repository.EmployeeRepository;
import com.pos.backend.repository.ProductRepository;
import com.pos.backend.repository.ShopRepository;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class MeakeaAuthService {

    private final EmployeeRepository employeeRepository;
    private final ShopRepository shopRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final seedProducts productSeeder;
    private final PasswordEncoder passwordEncoder;
    private final MeakeaProperties meakeaProperties;
    private final RestTemplate restTemplate = new RestTemplate();

    /**
     * Step 2 of Meakea Collab Spec:
     * Block anyone NOT verified by MEAKEA (403 Forbidden if verified != true, userId missing, or clientRole != CLIENT).
     * New Meakea users registered by default on POS are assigned the ADMIN role,
     * and can then create/assign STAFF and MANAGER accounts.
     */
    @Transactional
    public Employee mapMeakeaUser(
        boolean verified,
        String meakeaUserId,
        String email,
        String username,
        String clientRole
    ) {
        if (!verified || meakeaUserId == null || meakeaUserId.isBlank() || !"CLIENT".equalsIgnoreCase(clientRole)) {
            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Blocked: User is not a verified MEAKEA CLIENT account"
            );
        }

        Optional<Employee> existingOpt = employeeRepository.findByMeakeaUserId(meakeaUserId);
        if (existingOpt.isEmpty() && email != null && !email.isBlank()) {
            existingOpt = employeeRepository.findByEmailIgnoreCase(email.trim());
        }

        if (existingOpt.isPresent()) {
            Employee existing = existingOpt.get();
            if (Boolean.FALSE.equals(existing.getActive())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "User account is deactivated");
            }
            if (existing.getMeakeaUserId() == null || existing.getMeakeaUserId().isBlank()) {
                existing.setMeakeaUserId(meakeaUserId);
                existing = employeeRepository.save(existing);
            }
            seedShopIfEmpty(existing.getShopId());
            return existing;
        }

        String resolvedEmail = (email != null && !email.isBlank())
            ? email.trim()
            : meakeaUserId + "@meakea.local";
        String resolvedName = (username != null && !username.isBlank())
            ? username.trim()
            : resolvedEmail;

        // Create an isolated Shop owned by this Meakea Client (never shared with other Meakea clients)
        Shop shop = shopRepository.findByOwnerMeakeaUserId(meakeaUserId)
            .orElseGet(() -> shopRepository.save(Shop.builder()
                .name(resolvedName + "'s Shop")
                .ownerMeakeaUserId(meakeaUserId)
                .createdAt(LocalDateTime.now())
                .build()));

        Employee created = Employee.builder()
            .meakeaUserId(meakeaUserId)
            .shopId(shop.getId())
            .email(resolvedEmail)
            .fullName(resolvedName)
            .passwordHash(passwordEncoder.encode(UUID.randomUUID().toString()))
            .role("ADMIN")
            .active(true)
            .hiredAt(LocalDateTime.now())
            .createdAt(LocalDateTime.now())
            .build();

        Employee saved = employeeRepository.save(created);
        seedShopIfEmpty(shop.getId());
        return saved;
    }

    private void seedShopIfEmpty(Long shopId) {
        if (shopId != null
            && productRepository.findByShopId(shopId).isEmpty()
            && categoryRepository.findByShopIdOrderByIdAsc(shopId).isEmpty()) {
            productSeeder.seedForShop(shopId);
        }
    }

    /**
     * Step 3 of Meakea Collab Spec:
     * Exchange single-use ?code=mk_sso_...&appId=... server-to-server via POST /api/v1/auth/sso/exchange.
     */
    @Transactional
    public Employee exchangeSsoCode(String code, String appId) {
        if (code == null || code.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing code");
        }
        String effectiveAppId = (appId != null && !appId.isBlank()) ? appId : meakeaProperties.appId();
        if (effectiveAppId == null || effectiveAppId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing appId");
        }

        String url = meakeaProperties.gatewayUrl().replaceAll("/+$", "") + "/api/v1/auth/sso/exchange";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (meakeaProperties.tenantAppKey() != null && !meakeaProperties.tenantAppKey().isBlank()) {
            headers.set("X-Tenant-App-Key", meakeaProperties.tenantAppKey());
        }

        Map<String, String> body = Map.of("code", code, "appId", effectiveAppId);
        HttpEntity<Map<String, String>> entity = new HttpEntity<>(body, headers);

        ResponseEntity<Map<String, Object>> response;
        try {
            response = restTemplate.exchange(
                url,
                HttpMethod.POST,
                entity,
                new ParameterizedTypeReference<>() {}
            );
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid SSO ticket");
        }

        Map<String, Object> payload = response.getBody();
        if (!response.getStatusCode().is2xxSuccessful() || payload == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid SSO ticket");
        }

        boolean valid = Boolean.TRUE.equals(payload.get("valid"));
        String userId = payload.get("userId") != null ? String.valueOf(payload.get("userId")) : null;
        String email = payload.get("email") != null ? String.valueOf(payload.get("email")) : null;
        String username = payload.get("username") != null ? String.valueOf(payload.get("username")) : null;
        String clientRole = payload.get("clientRole") != null ? String.valueOf(payload.get("clientRole")) : null;

        return mapMeakeaUser(valid, userId, email, username, clientRole);
    }
}
