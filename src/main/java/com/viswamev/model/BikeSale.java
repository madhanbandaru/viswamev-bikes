package com.viswamev.model;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Entity
@Table(name = "bike_sales")
@Data
public class BikeSale {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String imeiNumber;

    private String bikeBrand;
    private String bikeModel;
    private String bikeColor;
    private String customerName;
    private String customerPhone;
    private String customerAddress;

    private String paymentMode; // EMI, ONLINE, CASH, CASH_ONLINE

    private double onRoadPrice;   // Reference only (calculations lo vaadamu)
    private double sellingPrice;  // Actual deal price (strictly deeni meede calculations)
    private double totalAmount;   // Synced with sellingPrice
    private double cashAmount;
    private double onlineAmount;
    private double amountKeptByUs;
    private double remainingShowroomAmount;

    private String emiDetails;
    private String soldBy;
    private LocalDateTime saleDate;
}