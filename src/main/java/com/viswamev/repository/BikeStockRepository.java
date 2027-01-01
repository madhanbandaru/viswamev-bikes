package com.viswamev.repository;

import com.viswamev.model.BikeStock;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface BikeStockRepository extends JpaRepository<BikeStock, Long> {
    Optional<BikeStock> findByChassisNumber(String chassisNumber);
    boolean existsByChassisNumber(String chassisNumber);
    List<BikeStock> findAllByOrderByStockInDateDesc();
}