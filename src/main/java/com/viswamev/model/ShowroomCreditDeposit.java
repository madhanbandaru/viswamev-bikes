package com.viswamev.model;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Entity
@Table(name = "showroom_credit_deposits")
@Data
public class ShowroomCreditDeposit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Double amount;

    private String paymentMode; // CASH, ONLINE / BANK_TRANSFER
    private String notes;
    private String addedBy;
    private LocalDateTime depositDate = LocalDateTime.now();
}