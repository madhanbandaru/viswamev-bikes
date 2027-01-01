package com.viswamev.repository;

import com.viswamev.model.BikeSale;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface BikeSaleRepository extends JpaRepository<BikeSale, Long> {
    Optional<BikeSale> findByChassisNumber(String chassisNumber);
    List<BikeSale> findByCustomerPhoneOrderBySaleDateDesc(String customerPhone);
    List<BikeSale> findAllByOrderBySaleDateDesc();
}