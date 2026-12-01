package com.trading.riskledger.ledger;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * 【職責】雙式記帳過帳：成交後寫入 journal_entry + 借貸 ledger_line。
 * 【技巧】同一交易內寫入借／貸兩列並立即驗證合計；失敗則整筆 rollback。
 * 【概念】借：用戶可用資金戶；貸：交割應付／持倉科目——任何時刻 Σ借 = Σ貸。
 */
@Service
public class LedgerPostingService {

    public static final String CASH_SUFFIX = ":CASH";
    public static final String POSITION_SUFFIX = ":POSITION";

    private final JournalEntryRepository journalEntryRepository;
    private final LedgerLineRepository ledgerLineRepository;
    private final LedgerAccountRepository ledgerAccountRepository;

    public LedgerPostingService(JournalEntryRepository journalEntryRepository,
                                LedgerLineRepository ledgerLineRepository,
                                LedgerAccountRepository ledgerAccountRepository) {
        this.journalEntryRepository = journalEntryRepository;
        this.ledgerLineRepository = ledgerLineRepository;
        this.ledgerAccountRepository = ledgerAccountRepository;
    }

    /**
     * 模擬買入成交過帳：借現金科目、貸持倉／交割應付科目。
     *
     * @param orderId         訂單 ID
     * @param tradingAccountId 交易帳戶
     * @param notional        成交名目金額
     * @param symbol          標的
     * @return 憑證 ID
     */
    @Transactional
    public Long postBuyFill(Long orderId, Long tradingAccountId, BigDecimal notional, String symbol) {
        if (notional == null || notional.signum() <= 0) {
            throw new IllegalArgumentException("notional must be positive");
        }
        LedgerAccount cash = requireAccount(cashCode(tradingAccountId));
        LedgerAccount position = requireAccount(positionCode(tradingAccountId));

        JournalEntry entry = journalEntryRepository.save(
                new JournalEntry(orderId, "BUY fill " + symbol + " notional=" + notional));

        ledgerLineRepository.save(LedgerLine.debit(entry.getId(), cash.getId(), notional));
        ledgerLineRepository.save(LedgerLine.credit(entry.getId(), position.getId(), notional));

        BigDecimal debitSum = ledgerLineRepository.findByJournalEntryId(entry.getId()).stream()
                .map(LedgerLine::getDebit)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal creditSum = ledgerLineRepository.findByJournalEntryId(entry.getId()).stream()
                .map(LedgerLine::getCredit)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (debitSum.compareTo(creditSum) != 0) {
            throw new IllegalStateException("ledger invariant broken: debit=" + debitSum + " credit=" + creditSum);
        }
        return entry.getId();
    }

    /**
     * 查詢系統全域借貸是否平衡。
     */
    @Transactional(readOnly = true)
    public boolean isGloballyBalanced() {
        return ledgerLineRepository.sumAllDebits().compareTo(ledgerLineRepository.sumAllCredits()) == 0;
    }

    @Transactional(readOnly = true)
    public BigDecimal cashBookBalance(Long tradingAccountId) {
        LedgerAccount cash = requireAccount(cashCode(tradingAccountId));
        // 現金科目：借方累積代表「資金消耗」；可用餘額 = 初始入金淨額 - 借方（見 Seed）
        return ledgerLineRepository.netBalance(cash.getId());
    }

    public static String cashCode(Long tradingAccountId) {
        return "ACC-" + tradingAccountId + CASH_SUFFIX;
    }

    public static String positionCode(Long tradingAccountId) {
        return "ACC-" + tradingAccountId + POSITION_SUFFIX;
    }

    private LedgerAccount requireAccount(String code) {
        return ledgerAccountRepository.findByCode(code)
                .orElseThrow(() -> new IllegalArgumentException("ledger account missing: " + code));
    }
}
