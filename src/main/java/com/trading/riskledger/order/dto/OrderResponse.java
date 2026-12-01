package com.trading.riskledger.order.dto;

import com.trading.riskledger.order.OrderSide;
import com.trading.riskledger.order.OrderStatus;

import java.math.BigDecimal;

/**
 * 【職責】下單回應 DTO（含 demoTrace 供前台 PROCESS FLOW）。
 */
public record OrderResponse(
        Long orderId,
        Long tradingAccountId,
        String idempotencyKey,
        String symbol,
        OrderSide side,
        BigDecimal quantity,
        BigDecimal price,
        BigDecimal notional,
        OrderStatus status,
        String rejectCode,
        String rejectReason,
        Long journalEntryId,
        DemoTrace demoTrace
) {
}
