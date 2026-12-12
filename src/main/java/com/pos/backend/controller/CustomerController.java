package com.pos.backend.controller;

import com.pos.backend.entity.Customer;
import com.pos.backend.repository.CustomerRepository;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/customers")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerRepository customerRepository;

    @GetMapping
    public List<Customer> getAll() {
        return customerRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    @PostMapping
    public Customer create(@RequestBody Customer customer) {
        if (customer.getTotalSpending() == null) {
            customer.setTotalSpending(BigDecimal.ZERO);
        }
        return customerRepository.save(customer);
    }

    @RequestMapping(value = "/{id}", method = {RequestMethod.PUT, RequestMethod.PATCH})
    public ResponseEntity<Customer> update(@PathVariable Long id, @RequestBody Customer updated) {
        return customerRepository.findById(id)
            .map(existing -> {
                if (updated.getName() != null && !updated.getName().isBlank()) {
                    existing.setName(updated.getName());
                }
                if (updated.getEmail() != null) {
                    existing.setEmail(updated.getEmail());
                }
                if (updated.getPhone() != null) {
                    existing.setPhone(updated.getPhone());
                }
                if (updated.getAddress() != null) {
                    existing.setAddress(updated.getAddress());
                }
                return ResponseEntity.ok(customerRepository.save(existing));
            })
            .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        customerRepository.deleteById(id);
        return ResponseEntity.noContent().build();
    }
}
