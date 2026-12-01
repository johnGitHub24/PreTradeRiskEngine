package com.trading.riskledger.ledger;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.util.List;

/**
 * 【職責】LedgerLine 持久化與借貸合計查詢。
 */
public interface LedgerLineRepository extends JpaRepository<LedgerLine, Long> {

    List<LedgerLine> findByJournalEntryId(Long journalEntryId);

    @Query("select coalesce(sum(l.debit), 0) from LedgerLine l")
    BigDecimal sumAllDebits();

    @Query("select coalesce(sum(l.credit), 0) from LedgerLine l")
    BigDecimal sumAllCredits();

    @Query("""
            select coalesce(sum(l.debit - l.credit), 0) from LedgerLine l
            where l.ledgerAccountId = :ledgerAccountId
            """)
    BigDecimal netBalance(Long ledgerAccountId);
}
