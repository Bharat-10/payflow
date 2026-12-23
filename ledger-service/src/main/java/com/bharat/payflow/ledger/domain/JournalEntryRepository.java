package com.bharat.payflow.ledger.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, Long> {

    boolean existsBySourceId(String sourceId);

    Optional<JournalEntry> findBySourceId(String sourceId);

    boolean existsByPaymentIdAndType(String paymentId, String type);
}
