package com.trading.riskledger.risk;

import com.trading.riskledger.order.OrderSide;

import java.math.BigDecimal;

/**
 * 【職責】規則鏈傳遞的下單上下文（不可變語意用 Record）。
 * 【概念】責任鏈各節點只讀 context，通過則往下；失敗拋 RiskRejectedException。
 */
public record RiskContext(
        Long tradingAccountId,
        String idempotencyKey,
        String symbol,
        OrderSide side,
        BigDecimal quantity,
        BigDecimal price,
        BigDecimal notional
) {
}
