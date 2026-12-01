package com.trading.riskledger;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 【職責】fintech-core-risk-ledger 啟動入口（Modular Monolith）。
 * 【技巧】本機預設 H2 + 記憶體 Atomic Hold；docker profile 接 Postgres + Redis Lua。
 * 【概念】交易前風控、原子預扣、雙式記帳收斂於同一進程，展示不變量與低延遲守門。
 */
@SpringBootApplication
public class PreTradeRiskLedgerApplication {

    public static void main(String[] args) {
        SpringApplication.run(PreTradeRiskLedgerApplication.class, args);
    }
}
