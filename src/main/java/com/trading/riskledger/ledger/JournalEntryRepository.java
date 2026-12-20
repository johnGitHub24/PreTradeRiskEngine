package com.trading.riskledger.ledger;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 【職責】JournalEntry 持久化存取。
 */
public interface JournalEntryRepository extends JpaRepository<JournalEntry, Long> {

    /** 冪等重送時回填原單的成交憑證 ID（一筆成交對應一張 journal）。 */
    Optional<JournalEntry> findFirstByOrderId(Long orderId);
}
