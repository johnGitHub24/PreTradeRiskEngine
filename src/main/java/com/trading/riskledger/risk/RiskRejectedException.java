package com.trading.riskledger.risk;

/**
 * 【職責】事前風控拒絕（對應 HTTP 422）。
 */
public class RiskRejectedException extends RuntimeException {

    private final String ruleCode;

    public RiskRejectedException(String ruleCode, String message) {
        super(message);
        this.ruleCode = ruleCode;
    }

    public String getRuleCode() {
        return ruleCode;
    }
}
