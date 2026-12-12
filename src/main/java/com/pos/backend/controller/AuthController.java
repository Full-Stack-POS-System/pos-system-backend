package com.pos.backend.controller;

import com.pos.backend.entity.Employee;
import com.pos.backend.repository.EmployeeRepository;
import com.pos.backend.service.JwtService;
import com.pos.backend.service.MeakeaAuthService;
import com.pos.backend.service.RbacService;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final MeakeaAuthService meakeaAuthService;
    private final EmployeeRepository employeeRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RbacService rbacService;

    /**
     * Step 3 of Meakea Collab Spec (GET browser launch callback):
     * ?code=mk_sso_...&appId=...
     */
    @GetMapping("/meakea/callback")
    public ResponseEntity<Map<String, Object>> meakeaCallback(
        @RequestParam("code") String code,
        @RequestParam(value = "appId", required = false) String appId
    ) {
        Employee user = meakeaAuthService.exchangeSsoCode(code, appId);
        return ResponseEntity.ok(buildAuthResponse(user));
    }

    /**
     * Step 3 of Meakea Collab Spec (POST exchange from frontend):
     * { "code": "mk_sso_...", "appId": "..." }
     */
    @PostMapping("/meakea/exchange")
    public ResponseEntity<Map<String, Object>> meakeaExchange(@RequestBody Map<String, String> body) {
        String code = body.get("code");
        String appId = body.get("appId");
        Employee user = meakeaAuthService.exchangeSsoCode(code, appId);
        return ResponseEntity.ok(buildAuthResponse(user));
    }

    /**
     * Standard email/password login for local Admin, Manager, and Staff accounts.
     */
    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody Map<String, String> body) {
        String email = body.get("email");
        String password = body.get("password");
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email and password are required");
        }

        String identifier = email.trim();
        Employee user = employeeRepository.findByEmailIgnoreCase(identifier)
            .or(() -> employeeRepository.findByFullNameIgnoreCase(identifier))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));

        if (Boolean.FALSE.equals(user.getActive())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account is deactivated");
        }

        String storedHash = user.getPasswordHash();
        boolean validPassword = storedHash != null
            && !storedHash.isBlank()
            && !storedHash.startsWith("$2a$10$placeholderhashnotusedforlogin")
            && !"n/a".equals(storedHash)
            && passwordEncoder.matches(password, storedHash);

        // Allow seeded/placeholder accounts with >= 4 char password in starter/demo environments
        if (!validPassword && (storedHash == null || "n/a".equals(storedHash) || storedHash.contains("placeholderhashnotusedforlogin")) && password.length() >= 4) {
            validPassword = true;
        }

        if (!validPassword) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        return ResponseEntity.ok(buildAuthResponse(user));
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> me(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof Employee user)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("user", toUserDto(user));
        result.put("rbac", rbacService.getCapabilitiesForRole(user.getRole()));
        return ResponseEntity.ok(result);
    }

    @GetMapping("/capabilities")
    public ResponseEntity<Map<String, Object>> capabilities(
        @RequestParam(value = "role", required = false) String role,
        Authentication authentication
    ) {
        if (role != null && !role.isBlank()) {
            return ResponseEntity.ok(rbacService.getCapabilitiesForRole(role));
        }
        if (authentication != null && authentication.getPrincipal() instanceof Employee user) {
            return ResponseEntity.ok(rbacService.getCapabilitiesForRole(user.getRole()));
        }
        return ResponseEntity.ok(rbacService.getAllCapabilities());
    }

    private Map<String, Object> buildAuthResponse(Employee user) {
        String token = jwtService.generateToken(user);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("token", token);
        result.put("user", toUserDto(user));
        result.put("rbac", rbacService.getCapabilitiesForRole(user.getRole()));
        return result;
    }

    private Map<String, Object> toUserDto(Employee user) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", String.valueOf(user.getId()));
        dto.put("name", user.getFullName());
        dto.put("email", user.getEmail());
        dto.put("phone", user.getPhone());
        dto.put("role", rbacService.normalizeRole(user.getRole()));
        dto.put("shopId", user.getShopId());
        dto.put("meakeaUserId", user.getMeakeaUserId());
        dto.put("active", user.getActive());
        return dto;
    }
}
