package com.pos.backend.controller;

import com.pos.backend.config.ShopContext;
import com.pos.backend.entity.Employee;
import com.pos.backend.repository.EmployeeRepository;
import com.pos.backend.service.RbacService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class StaffController {

    private final EmployeeRepository employeeRepository;
    private final PasswordEncoder passwordEncoder;
    private final RbacService rbacService;

    @GetMapping({"/staff", "/employees"})
    public List<Employee> getAll() {
        return employeeRepository.findByShopIdOrderByIdAsc(ShopContext.getShopId());
    }

    @PostMapping({"/staff", "/employees"})
    public Employee create(@RequestBody Map<String, Object> body) {
        String name = firstNonBlank(str(body.get("name")), str(body.get("fullName")));
        if (name == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name is required");
        }
        String email = str(body.get("email"));
        if (email == null) {
            email = "staff-" + System.currentTimeMillis() + "@pos.local";
        }
        if (employeeRepository.findByEmailIgnoreCase(email).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already exists");
        }

        String rawPassword = str(body.get("password"));
        String passwordHash = rawPassword != null
            ? passwordEncoder.encode(rawPassword)
            : passwordEncoder.encode("password");

        String role = rbacService.normalizeRole(str(body.get("role")));
        Boolean active = body.get("active") instanceof Boolean b ? b : Boolean.TRUE;

        Employee employee = Employee.builder()
            .shopId(ShopContext.getShopId())
            .fullName(name)
            .email(email)
            .phone(str(body.get("phone")))
            .passwordHash(passwordHash)
            .role(role)
            .active(active)
            .hiredAt(LocalDateTime.now())
            .createdAt(LocalDateTime.now())
            .build();

        return employeeRepository.save(employee);
    }

    @RequestMapping(value = {"/staff/{id}", "/employees/{id}"}, method = {RequestMethod.PUT, RequestMethod.PATCH})
    public ResponseEntity<Employee> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long shopId = ShopContext.getShopId();
        return employeeRepository.findById(id)
            .filter(existing -> shopId.equals(existing.getShopId()))
            .map(existing -> {
                String name = firstNonBlank(str(body.get("name")), str(body.get("fullName")));
                if (name != null) {
                    existing.setFullName(name);
                }
                String email = str(body.get("email"));
                if (email != null) {
                    existing.setEmail(email);
                }
                if (body.containsKey("phone")) {
                    existing.setPhone(str(body.get("phone")));
                }
                String role = str(body.get("role"));
                if (role != null) {
                    existing.setRole(rbacService.normalizeRole(role));
                }
                if (body.get("active") instanceof Boolean b) {
                    existing.setActive(b);
                }
                String rawPassword = str(body.get("password"));
                if (rawPassword != null && rawPassword.length() >= 4) {
                    existing.setPasswordHash(passwordEncoder.encode(rawPassword));
                }
                return ResponseEntity.ok(employeeRepository.save(existing));
            })
            .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping({"/staff/{id}", "/employees/{id}"})
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long shopId = ShopContext.getShopId();
        return employeeRepository.findById(id)
            .filter(existing -> shopId.equals(existing.getShopId()))
            .map(existing -> {
                employeeRepository.delete(existing);
                return ResponseEntity.noContent().<Void>build();
            })
            .orElse(ResponseEntity.notFound().build());
    }

    private String str(Object val) {
        if (val == null) return null;
        String s = String.valueOf(val).trim();
        return s.isEmpty() ? null : s;
    }

    private String firstNonBlank(String a, String b) {
        return a != null ? a : b;
    }
}
