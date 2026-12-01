package com.trading.riskledger.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * 【職責】下單成交／風控拒絕計數（對齊 FinTechDemo Micrometer 習慣）。
 * 【技巧】Prometheus scrape：/actuator/prometheus → risk_ledger_orders_*。
 * 【概念】觀測與業務狀態分離；面試可口述「熱路徑指標不上 DB」。
 */
@Component
public class OrderMetrics {

    private final Counter filled;
    private final Counter rejected;

    public OrderMetrics(MeterRegistry registry) {
        this.filled = Counter.builder("risk_ledger.orders.filled")
                .description("Orders that passed risk and posted ledger")
                .register(registry);
        this.rejected = Counter.builder("risk_ledger.orders.rejected")
                .description("Orders rejected by pre-trade risk")
                .register(registry);
    }

    public void incrementFilled() {
        filled.increment();
    }

    public void incrementRejected() {
        rejected.increment();
    }
}
