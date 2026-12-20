package com.trading.riskledger.support;

import com.trading.riskledger.ledger.JournalEntry;
import com.trading.riskledger.ledger.JournalEntryRepository;
import com.trading.riskledger.ledger.LedgerLine;
import com.trading.riskledger.ledger.LedgerLineRepository;
import com.trading.riskledger.order.OrderRecord;
import com.trading.riskledger.order.OrderRecordRepository;
import com.trading.riskledger.order.OrderStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 【職責】單一交易帳戶的 DB 終態快照：訂單筆數、成交分錄張數、成交分錄借貸合計。
 * <p>【技巧】只看「本帳戶訂單」對應的 journal／ledger_line，不受其他測試或 Demo 種子資料影響；
 * 用 {@code findAll} 再過濾，不為了測試在主程式加查詢方法。
 * <p>【概念】風險情境要斷言「錢只動了一次」，看回應不夠，要直接數帳本列。
 *
 * @param orders         本帳戶訂單總筆數
 * @param filled         FILLED 筆數
 * @param rejected       REJECTED 筆數
 * @param journals       本帳戶成交對應的 journal_entry 張數
 * @param fillDebitSum   這些 journal 的借方合計
 * @param fillCreditSum  這些 journal 的貸方合計
 */
public record AccountBook(long orders, long filled, long rejected, long journals,
                          BigDecimal fillDebitSum, BigDecimal fillCreditSum) {

    /**
     * 讀取指定帳戶的帳本終態。
     */
    public static AccountBook of(Long tradingAccountId,
                                 OrderRecordRepository orders,
                                 JournalEntryRepository journals,
                                 LedgerLineRepository lines) {
        List<OrderRecord> accountOrders = orders.findByTradingAccountIdOrderByIdDesc(tradingAccountId);
        Set<Long> orderIds = accountOrders.stream().map(OrderRecord::getId).collect(Collectors.toSet());
        Set<Long> journalIds = journals.findAll().stream()
                .filter(j -> j.getOrderId() != null && orderIds.contains(j.getOrderId()))
                .map(JournalEntry::getId)
                .collect(Collectors.toSet());
        List<LedgerLine> fillLines = lines.findAll().stream()
                .filter(l -> journalIds.contains(l.getJournalEntryId()))
                .toList();
        return new AccountBook(
                accountOrders.size(),
                accountOrders.stream().filter(o -> o.getStatus() == OrderStatus.FILLED).count(),
                accountOrders.stream().filter(o -> o.getStatus() == OrderStatus.REJECTED).count(),
                journalIds.size(),
                fillLines.stream().map(LedgerLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add),
                fillLines.stream().map(LedgerLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add));
    }
}
