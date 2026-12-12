package com.pos.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RbacService {

    private final ObjectMapper objectMapper;
    private Map<String, Object> fullConfig = Collections.emptyMap();
    private JsonNode rolesNode;

    @PostConstruct
    @SuppressWarnings("unchecked")
    public void loadSeed() {
        try (InputStream is = new ClassPathResource("seed/auth-capabilities.json").getInputStream()) {
            JsonNode root = objectMapper.readTree(is);
            this.rolesNode = root.path("roles");
            this.fullConfig = objectMapper.convertValue(root, Map.class);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load seed/auth-capabilities.json", e);
        }
    }

    public String normalizeRole(String role) {
        if (role == null || role.isBlank()) {
            return "STAFF";
        }
        String upper = role.trim().toUpperCase();
        if ("CASHIER".equals(upper)) {
            return "STAFF";
        }
        return upper;
    }

    public Map<String, Object> getAllCapabilities() {
        return fullConfig;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getCapabilitiesForRole(String role) {
        String normalized = normalizeRole(role);
        JsonNode roleNode = rolesNode.path(normalized);
        if (roleNode.isMissingNode()) {
            roleNode = rolesNode.path("STAFF");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("role", normalized);
        result.put("label", roleNode.path("label").asText(normalized));
        result.put("grantAll", roleNode.path("grantAll").asBoolean(false));
        result.put("routes", objectMapper.convertValue(roleNode.path("routes"), List.class));
        result.put("capabilities", objectMapper.convertValue(roleNode.path("capabilities"), Map.class));
        return result;
    }

    public boolean hasCapability(String role, String resource, String action) {
        String normalized = normalizeRole(role);
        if ("ADMIN".equals(normalized)) {
            return !"customers".equalsIgnoreCase(resource);
        }
        JsonNode roleNode = rolesNode.path(normalized);
        if (roleNode.isMissingNode()) {
            return false;
        }
        JsonNode actionsNode = roleNode.path("capabilities").path(resource);
        if (!actionsNode.isArray()) {
            return false;
        }
        for (JsonNode item : actionsNode) {
            if (action.equalsIgnoreCase(item.asText())) {
                return true;
            }
        }
        return false;
    }
}
