package com.trading.riskledger.risk;

import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 【職責】事前風控守門：依 @Order 串接責任鏈執行全部規則。
 * 【技巧】Spring 注入 List&lt;RiskRule&gt; 已按 @Order 排序；新增規則只需加 @Component。
 * 【概念】Chain of Responsibility 讓規則可單測、可擴充，且熱路徑同步攔截。
 */
@Service
public class PreTradeRiskGuard {

    private final List<RiskRule> rules;

    public PreTradeRiskGuard(List<RiskRule> rules) {
        this.rules = List.copyOf(rules);
    }

    /**
     * 依序執行規則；任一拒絕即拋 RiskRejectedException。
     */
    public void evaluate(RiskContext context) {
        for (RiskRule rule : rules) {
            rule.check(context);
        }
    }

    /** 測試／診斷用：目前掛載的規則數。 */
    public int ruleCount() {
        return rules.size();
    }
}
