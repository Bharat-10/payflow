package com.bharat.payflow.ledger.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface LedgerAccountRepository extends JpaRepository<LedgerAccount, Long> {

    Optional<LedgerAccount> findByName(String name);

    @Query("SELECT COALESCE(SUM(a.balance), 0) FROM LedgerAccount a")
    long sumOfAllBalances();
}
