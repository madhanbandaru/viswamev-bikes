package com.viswamev.model;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Entity
@Table(name = "bike_extra_fittings")
@Data
public class ExtraFitting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String imeiNumber;

    private String customerName;
    private String customerPhone;

    // Stores formatted breakdown e.g. "Crash Guard: ₹1,500, Floor Mat: ₹450"
    @Column(length = 1000)
    private String itemsSummary;

    private double totalAmount;
    private String addedBy;
    private LocalDateTime createdDate;
}