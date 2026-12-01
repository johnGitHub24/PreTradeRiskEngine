package com.trading.riskledger.risk.chain;

import com.trading.riskledger.config.RiskProperties;
import com.trading.riskledger.order.OrderSide;
import com.trading.riskledger.risk.RiskContext;
import com.trading.riskledger.risk.RiskRejectedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Case RISK-002：肥手指偏離超過 ±10% 拒絕；界內通過。
 */
class FatFingerRuleTest {

    private FatFingerRule rule;

    @BeforeEach
    void setUp() {
        RiskProperties props = new RiskProperties();
        props.setRefPrices(Map.of("AAPL", new BigDecimal("180.00")));
        props.getFatFinger().setMaxDeviationPct(new BigDecimal("0.10"));
        props.setMaxNotional(new BigDecimal("1000000"));
        rule = new FatFingerRule(props);
    }

    @Test
    void passesWhenWithinBand() {
        RiskContext ctx = ctx(new BigDecimal("180"), new BigDecimal("1"), new BigDecimal("180"));
        assertDoesNotThrow(() -> rule.check(ctx));
    }

    @Test
    void rejectsWhenDeviationExceeds10Pct() {
        RiskContext ctx = ctx(new BigDecimal("220"), new BigDecimal("1"), new BigDecimal("220"));
        RiskRejectedException ex = assertThrows(RiskRejectedException.class, () -> rule.check(ctx));
        assertEquals(FatFingerRule.CODE, ex.getRuleCode());
    }

    private static RiskContext ctx(BigDecimal price, BigDecimal qty, BigDecimal notional) {
        return new RiskContext(1L, "k1", "AAPL", OrderSide.BUY, qty, price, notional);
    }
}
