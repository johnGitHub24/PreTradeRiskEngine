package com.trading.riskledger.order.demo;

import com.trading.riskledger.order.dto.DemoHop;
import com.trading.riskledger.order.dto.DemoTrace;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 【職責】組裝下單成功／風控拒絕的 demoTrace（對齊 FinTechDemo DemoTraceFactory）。
 * 【技巧】單體埠固定 8096；hops 反映責任鏈模組而非微服務拆分。
 * 【概念】輕量展演契約，讓前台能畫出「風控 → 撮合 → 過帳」事實路徑。
 */
public final class DemoTraceFactory {

    private static final int PORT = 8096;

    private DemoTraceFactory() {
    }

    public static DemoTrace forFilled(Long orderId, String holdMode) {
        List<DemoHop> hops = new ArrayList<>();
        hops.add(DemoHop.of("idempotency", PORT, true, "X-Idempotency-Key accepted"));
        hops.add(DemoHop.of("fat-finger", PORT, true, "price within ±10% band"));
        hops.add(DemoHop.of("rate-limit", PORT, true, "under per-second cap"));
        hops.add(DemoHop.of("atomic-hold", PORT, true, "hold mode=" + holdMode));
        hops.add(DemoHop.of("matching", PORT, true, "simulated full fill"));
        hops.add(DemoHop.of("ledger", PORT, true, "double-entry posted"));
        return build("PLACE_ORDER", orderId, "FILLED", hops);
    }

    public static DemoTrace forRejected(String ruleCode, String reason) {
        List<DemoHop> hops = new ArrayList<>();
        hops.add(DemoHop.of("risk-guard", PORT, false, ruleCode + ": " + reason));
        return build("PLACE_ORDER", null, "REJECTED", hops);
    }

    private static DemoTrace build(String action, Long orderId, String status, List<DemoHop> hops) {
        return new DemoTrace(
                UUID.randomUUID().toString(),
                action,
                orderId,
                status,
                List.copyOf(hops),
                Instant.now());
    }
}
