package com.trading.riskledger.order.dto;

import com.trading.riskledger.order.OrderSide;
import com.trading.riskledger.order.OrderStatus;

import java.math.BigDecimal;

/**
 * 【職責】下單回應 DTO（含 demoTrace 供前台 PROCESS FLOW）。
 * 【概念】{@code replayed=true} 代表這次是同一冪等鍵的重送：回傳的是第一次建立的那張單，
 * 本次沒有再預扣、沒有再過帳（demoTrace／journalEntryId 為 null）。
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
        DemoTrace demoTrace,
        boolean replayed
) {
}
