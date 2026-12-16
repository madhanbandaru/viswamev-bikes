package com.viswamev.repository;

import com.viswamev.model.ExtraFitting;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ExtraFittingRepository extends JpaRepository<ExtraFitting, Long> {
    List<ExtraFitting> findAllByOrderByCreatedDateDesc();
    List<ExtraFitting> findByImeiNumberOrderByCreatedDateDesc(String imeiNumber);
}