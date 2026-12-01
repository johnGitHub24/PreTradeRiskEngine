package com.trading.riskledger.risk;

import com.trading.riskledger.order.OrderSide;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Case RISK-001：責任鏈依序執行；中途拒絕不再往下。
 */
class PreTradeRiskGuardTest {

    @Test
    void stopsAtFirstRejection() {
        AtomicInteger calls = new AtomicInteger();
        RiskRule pass = ctx -> calls.incrementAndGet();
        RiskRule reject = ctx -> {
            calls.incrementAndGet();
            throw new RiskRejectedException("X", "no");
        };
        RiskRule never = ctx -> calls.incrementAndGet();

        PreTradeRiskGuard guard = new PreTradeRiskGuard(List.of(pass, reject, never));
        RiskContext ctx = new RiskContext(1L, "k", "AAPL", OrderSide.BUY,
                BigDecimal.ONE, new BigDecimal("180"), new BigDecimal("180"));

        assertThrows(RiskRejectedException.class, () -> guard.evaluate(ctx));
        assertEquals(2, calls.get());
    }
}
