package com.viswamev.repository;

import com.viswamev.model.SparePartSale;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface SparePartSaleRepository extends JpaRepository<SparePartSale, Long> {
    List<SparePartSale> findAllByOrderBySaleDateDesc();
    List<SparePartSale> findByChassisNumberOrderBySaleDateDesc(String chassisNumber);
    List<SparePartSale> findByCustomerPhoneOrderBySaleDateDesc(String customerPhone);
}