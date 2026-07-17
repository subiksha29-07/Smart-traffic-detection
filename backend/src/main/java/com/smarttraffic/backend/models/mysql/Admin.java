package com.smarttraffic.backend.models.mysql;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "admin")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class Admin {

    @Id
    @Builder.Default
    private Integer id = 1;   // always 1 — single admin

    @Builder.Default
    @Column(nullable = false)
    private String customId = "A101";

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String password;

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
