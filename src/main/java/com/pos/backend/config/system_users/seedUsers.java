package com.pos.backend.config.system_users;

import com.pos.backend.entity.Employee;
import com.pos.backend.repository.EmployeeRepository;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class seedUsers implements CommandLineRunner {

    private static final String DEFAULT_PASSWORD = "@STRONGPASSWORD";

    private final EmployeeRepository employeeRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(String... args) {
        List<SeedUser> users = List.of(
            new SeedUser("theng.admin", "theng.admin@pos.local", "ADMIN"),
            new SeedUser("lip.manager", "lip.manager@pos.local", "MANAGER"),
            new SeedUser("lip.staff", "lip.staff@pos.local", "STAFF")
        );

        for (SeedUser u : users) {
            employeeRepository.findByEmailIgnoreCase(u.email()).orElseGet(() ->
                employeeRepository.save(Employee.builder()
                    .fullName(u.username())
                    .email(u.email())
                    .passwordHash(passwordEncoder.encode(DEFAULT_PASSWORD))
                    .role(u.role())
                    .active(true)
                    .hiredAt(LocalDateTime.now())
                    .createdAt(LocalDateTime.now())
                    .build())
            );
        }
    }

    private record SeedUser(String username, String email, String role) {}
}
