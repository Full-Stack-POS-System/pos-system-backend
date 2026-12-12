package com.pos.backend.controller;

import com.pos.backend.entity.Employee;
import com.pos.backend.repository.EmployeeRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class StaffController {

    private final EmployeeRepository employeeRepository;

    @GetMapping({"/staff", "/employees"})
    public List<Employee> getAll() {
        return employeeRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
    }

    @PostMapping({"/staff", "/employees"})
    public Employee create(@RequestBody Employee employee) {
        if (employee.getPasswordHash() == null || employee.getPasswordHash().isBlank()) {
            employee.setPasswordHash("n/a");
        }
        if (employee.getEmail() == null || employee.getEmail().isBlank()) {
            employee.setEmail("staff-" + System.currentTimeMillis() + "@pos.local");
        }
        if (employee.getRole() == null || employee.getRole().isBlank()) {
            employee.setRole("CASHIER");
        }
        return employeeRepository.save(employee);
    }

    @PutMapping({"/staff/{id}", "/employees/{id}"})
    public ResponseEntity<Employee> update(@PathVariable Long id, @RequestBody Employee updated) {
        return employeeRepository.findById(id)
            .map(existing -> {
                if (updated.getFullName() != null && !updated.getFullName().isBlank()) {
                    existing.setFullName(updated.getFullName());
                }
                if (updated.getEmail() != null && !updated.getEmail().isBlank()) {
                    existing.setEmail(updated.getEmail());
                }
                if (updated.getRole() != null && !updated.getRole().isBlank()) {
                    existing.setRole(updated.getRole());
                }
                if (updated.getActive() != null) {
                    existing.setActive(updated.getActive());
                }
                return ResponseEntity.ok(employeeRepository.save(existing));
            })
            .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping({"/staff/{id}", "/employees/{id}"})
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        employeeRepository.deleteById(id);
        return ResponseEntity.noContent().build();
    }
}
