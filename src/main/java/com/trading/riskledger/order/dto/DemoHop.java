package com.trading.riskledger.order.dto;

/**
 * 【職責】demoTrace 單一 hop（過程步驟；對齊 FinTechDemo DemoHop）。
 */
public record DemoHop(
        String module,
        int port,
        boolean ok,
        String detail
) {
    public static DemoHop of(String module, int port, boolean ok, String detail) {
        return new DemoHop(module, port, ok, detail);
    }
}
