package com.trading.riskledger.risk;

/**
 * 【職責】單一事前風控規則（責任鏈節點）。
 * 【技巧】通過則靜默返回；拒絕拋 RiskRejectedException。
 */
@FunctionalInterface
public interface RiskRule {

    void check(RiskContext context);
}
