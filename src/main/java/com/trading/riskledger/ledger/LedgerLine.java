package com.trading.riskledger.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * 【職責】日記帳分錄列（單邊借或貸）。
 * 【技巧】Lombok 產生 accessor；工廠方法 {@link #debit}/{@link #credit} 保證單邊。
 * 【概念】Σ debit = Σ credit 是系統不變量（Invariant）。
 */
@Entity
@Table(name = "ledger_line")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LedgerLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "journal_entry_id", nullable = false)
    private Long journalEntryId;

    @Column(name = "ledger_account_id", nullable = false)
    private Long ledgerAccountId;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal debit = BigDecimal.ZERO;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal credit = BigDecimal.ZERO;

    public static LedgerLine debit(Long journalEntryId, Long ledgerAccountId, BigDecimal amount) {
        LedgerLine line = new LedgerLine();
        line.setJournalEntryId(journalEntryId);
        line.setLedgerAccountId(ledgerAccountId);
        line.setDebit(amount);
        line.setCredit(BigDecimal.ZERO);
        return line;
    }

    public static LedgerLine credit(Long journalEntryId, Long ledgerAccountId, BigDecimal amount) {
        LedgerLine line = new LedgerLine();
        line.setJournalEntryId(journalEntryId);
        line.setLedgerAccountId(ledgerAccountId);
        line.setDebit(BigDecimal.ZERO);
        line.setCredit(amount);
        return line;
    }
}
