package com.trading.riskledger.account;

import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.ledger.LedgerLineRepository;
import com.trading.riskledger.ledger.LedgerPostingService;
import com.trading.riskledger.order.OrderRecordRepository;
import com.trading.riskledger.order.OrderStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 【職責】帳戶／帳本查詢（可用額度、借貸合計、成交計數）。
 * 【技巧】面試展示不變量時用 GET /api/v1/accounts/{id}/snapshot。
 */
@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final TradingAccountRepository tradingAccountRepository;
    private final AtomicHoldService atomicHoldService;
    private final LedgerLineRepository ledgerLineRepository;
    private final OrderRecordRepository orderRecordRepository;

    public AccountController(TradingAccountRepository tradingAccountRepository,
                             AtomicHoldService atomicHoldService,
                             LedgerLineRepository ledgerLineRepository,
                             OrderRecordRepository orderRecordRepository) {
        this.tradingAccountRepository = tradingAccountRepository;
        this.atomicHoldService = atomicHoldService;
        this.ledgerLineRepository = ledgerLineRepository;
        this.orderRecordRepository = orderRecordRepository;
    }

    /**
     * 依帳戶代號查詢（前台載入 DEMO-001）。
     */
    @GetMapping("/by-code/{code}")
    public Map<String, Object> byCode(@PathVariable String code) {
        TradingAccount account = tradingAccountRepository.findByAccountCode(code)
                .orElseThrow(() -> new IllegalArgumentException("trading account not found: " + code));
        return Map.of(
                "tradingAccountId", account.getId(),
                "accountCode", account.getAccountCode(),
                "displayName", account.getDisplayName());
    }

    /**
     * 帳戶快照：Hold 可用額、全域借貸、成交／拒絕筆數。
     */
    @GetMapping("/{id}/snapshot")
    public Map<String, Object> snapshot(@PathVariable Long id) {
        tradingAccountRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("trading account not found: " + id));
        BigDecimal debits = ledgerLineRepository.sumAllDebits();
        BigDecimal credits = ledgerLineRepository.sumAllCredits();
        return Map.of(
                "tradingAccountId", id,
                "available", atomicHoldService.getAvailable(id),
                "cashLedgerCode", LedgerPostingService.cashCode(id),
                "sumDebits", debits,
                "sumCredits", credits,
                "ledgerBalanced", debits.compareTo(credits) == 0,
                "filledCount", orderRecordRepository.countByTradingAccountIdAndStatus(id, OrderStatus.FILLED),
                "rejectedCount", orderRecordRepository.countByTradingAccountIdAndStatus(id, OrderStatus.REJECTED)
        );
    }
}
