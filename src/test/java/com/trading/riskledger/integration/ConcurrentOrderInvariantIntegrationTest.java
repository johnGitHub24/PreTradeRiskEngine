package com.trading.riskledger.integration;

import com.trading.riskledger.account.AccountBootstrapService;
import com.trading.riskledger.account.TradingAccount;
import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.ledger.LedgerLineRepository;
import com.trading.riskledger.order.OrderRecordRepository;
import com.trading.riskledger.order.OrderService;
import com.trading.riskledger.order.OrderSide;
import com.trading.riskledger.order.OrderStatus;
import com.trading.riskledger.order.dto.OrderRequest;
import com.trading.riskledger.risk.RiskRejectedException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Case CONC-001：帳戶 10,000、50 筆各 500 併發下單 → 恰 20 成／30 拒、餘額 0、借貸相等。
 * <p>
 * 面試亮點：高併發下資金零誤差 + 雙式記帳不變量。
 */
@SpringBootTest
@Tag("integration")
class ConcurrentOrderInvariantIntegrationTest {

    @Autowired
    private AccountBootstrapService accountBootstrapService;
    @Autowired
    private OrderService orderService;
    @Autowired
    private AtomicHoldService atomicHoldService;
    @Autowired
    private OrderRecordRepository orderRecordRepository;
    @Autowired
    private LedgerLineRepository ledgerLineRepository;

    @Test
    void conc001_fiftyOrdersOf500Against10000() throws Exception {
        TradingAccount account = accountBootstrapService.openWithFunds(
                "CONC-" + UUID.randomUUID().toString().substring(0, 8),
                "Concurrent Demo",
                new BigDecimal("10000.0000"));

        // FUND 基準價 500，單筆 qty=1 → notional 恰 500，通過肥手指
        BigDecimal qty = BigDecimal.ONE;
        BigDecimal price = new BigDecimal("500.00");
        String symbol = "FUND";
        int total = 50;

        AtomicInteger filled = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < total; i++) {
            final int idx = i;
            tasks.add(() -> {
                OrderRequest req = new OrderRequest(account.getId(), symbol, OrderSide.BUY, qty, price);
                try {
                    orderService.placeOrder(req, "conc-" + account.getId() + "-" + idx);
                    filled.incrementAndGet();
                } catch (RiskRejectedException ex) {
                    rejected.incrementAndGet();
                }
                return null;
            });
        }

        List<Future<Void>> futures = pool.invokeAll(tasks);
        for (Future<Void> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertEquals(20, filled.get(), "exactly 20 fills");
        assertEquals(30, rejected.get(), "exactly 30 rejects");
        assertEquals(20, orderRecordRepository.countByTradingAccountIdAndStatus(account.getId(), OrderStatus.FILLED));
        assertEquals(30, orderRecordRepository.countByTradingAccountIdAndStatus(account.getId(), OrderStatus.REJECTED));
        assertEquals(0, atomicHoldService.getAvailable(account.getId()).compareTo(BigDecimal.ZERO));
        assertEquals(0, ledgerLineRepository.sumAllDebits().compareTo(ledgerLineRepository.sumAllCredits()));
    }
}
