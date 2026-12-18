package com.viswamev.repository;

import com.viswamev.model.ShowroomCreditDeposit;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ShowroomCreditDepositRepository extends JpaRepository<ShowroomCreditDeposit, Long> {
    List<ShowroomCreditDeposit> findAllByOrderByDepositDateDesc();
}