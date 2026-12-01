package com.trading.riskledger.matching;

import com.trading.riskledger.order.OrderSide;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 【職責】簡化版模擬撮合：風控通過後視為立即全數成交。
 * 【技巧】回傳 FillEvent Record；真實撮合可替換而不改過帳介面。
 * 【概念】MVP 聚焦風控＋帳本不變量，撮合刻意極簡。
 */
@Component
public class SimulatedMatchingEngine {

    /**
     * 模擬立即全成。
     */
    public FillEvent match(String symbol, OrderSide side, BigDecimal quantity, BigDecimal price) {
        BigDecimal notional = quantity.multiply(price);
        return new FillEvent(symbol, side, quantity, price, notional);
    }

    /**
     * 成交回報。
     */
    public record FillEvent(
            String symbol,
            OrderSide side,
            BigDecimal quantity,
            BigDecimal price,
            BigDecimal notional
    ) {
    }
}
