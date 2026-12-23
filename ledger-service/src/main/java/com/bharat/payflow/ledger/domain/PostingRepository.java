package com.bharat.payflow.ledger.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PostingRepository extends JpaRepository<Posting, Long> {

    /** Number of journal entries whose debits and credits don't match. Must always be 0. */
    @Query(value = """
            SELECT COUNT(*) FROM (
              SELECT entry_id
              FROM ledger_postings
              GROUP BY entry_id
              HAVING SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE -amount END) <> 0
            ) unbalanced
            """, nativeQuery = true)
    long countUnbalancedEntries();

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Posting p WHERE p.direction = com.bharat.payflow.ledger.domain.Direction.DEBIT")
    long totalDebits();

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Posting p WHERE p.direction = com.bharat.payflow.ledger.domain.Direction.CREDIT")
    long totalCredits();
}
