package com.viswamev.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Entity
@Table(name = "viswam_bike_stock")
@Data
@NoArgsConstructor
public class BikeStock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String chassisNumber;

    @Column(nullable = false)
    private String brand;

    @Column(nullable = false)
    private String modelName;

    private String color;

    @Column(nullable = false)
    private Double onRoadPrice;

    @Column(nullable = false)
    private String status = "IN_STOCK"; // IN_STOCK, SOLD, RETURNED_TO_SHOWROOM

    private String purchaseSource = "ADMIN_CASH"; // ADMIN_CASH or SHOWROOM_MONEY
    private String addedBy;
    private LocalDateTime stockInDate = LocalDateTime.now();
    private LocalDateTime stockOutDate;
    private String returnReason;
}