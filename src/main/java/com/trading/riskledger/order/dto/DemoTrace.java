package com.trading.riskledger.order.dto;

import java.time.Instant;
import java.util.List;

/**
 * 【職責】下單過程展演契約（對齊 FinTechDemo demoTrace，供前台 PROCESS FLOW）。
 */
public record DemoTrace(
        String traceId,
        String action,
        Long orderId,
        String status,
        List<DemoHop> hops,
        Instant at
) {
}
