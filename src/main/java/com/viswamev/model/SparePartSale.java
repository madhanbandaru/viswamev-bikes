package com.viswamev.model;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Entity
@Table(name = "spare_part_sales")
@Data
public class SparePartSale {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String chassisNumber; // Showroom bike OR outside bike Chassis Number (optional/free text)
    private String customerName;
    private String customerPhone;

    @Column(columnDefinition = "TEXT")
    private String partsSummary; // e.g., "Crash Guard (₹1200), Helmet (₹800)"

    private double totalAmount;
    private String paymentMode; // CASH, ONLINE, CASH_ONLINE
    private double cashAmount;
    private double onlineAmount;

    private String soldBy;
    private LocalDateTime saleDate;
}