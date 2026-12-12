package com.pos.backend.entity;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.*;

@Entity
@Table(name = "employees")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Employee {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonProperty("name")
    @JsonAlias({"fullName", "full_name"})
    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "phone")
    private String phone;

    @Column(name = "meakea_user_id", unique = true)
    private String meakeaUserId;

    @Column(name = "shop_id", nullable = false)
    @Builder.Default
    private Long shopId = 1L;

    @JsonIgnore
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    @Builder.Default
    private String role = "STAFF";

    @Column(nullable = false)
    @Builder.Default
    private Boolean active = true;

    @Column(name = "hired_at", nullable = false)
    @Builder.Default
    private LocalDateTime hiredAt = LocalDateTime.now();

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    @JsonProperty("fullName")
    public String getFullName() {
        return fullName;
    }
}
