package com.smarttraffic.backend.models.mysql;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;

@Entity
@Table(name = "vehicles")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class Vehicle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String vehicleNumber;

    private String ownerName;
    private String ownerEmail;
    private String ownerContact;
    private String vehicleType;
    private LocalDate registrationDate;
    private boolean insuranceValid;
    private boolean pucValid;

    @Builder.Default
    @Column(name = "is_missing", nullable = false)
    private boolean isMissing = false;
}
