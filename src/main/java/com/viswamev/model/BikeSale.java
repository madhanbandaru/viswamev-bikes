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
    private String chassisNumber;

    private String bikeBrand;
    private String bikeModel;
    private String bikeColor;
    private String customerName;
    private String customerPhone;
    private String customerAddress;

    private String paymentMode;

    private Double onRoadPrice;
    private Double sellingPrice;
    private double totalAmount;
    private double cashAmount;
    private double onlineAmount;
    private double amountKeptByUs;
    private double remainingShowroomAmount;

    private String emiDetails;
    private String soldBy;
    private LocalDateTime saleDate;
}