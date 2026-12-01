package com.trading.riskledger.ledger;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 【職責】JournalEntry 持久化存取。
 */
public interface JournalEntryRepository extends JpaRepository<JournalEntry, Long> {
}
