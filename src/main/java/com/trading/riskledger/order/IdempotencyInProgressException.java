package com.trading.riskledger.order;

/**
 * 【職責】同一冪等鍵的第一筆請求還在處理、等待逾時仍未提交時拋出（對應 HTTP 409）。
 * 【概念】不是業務拒絕也不是系統故障：用戶端稍後用同一個鍵重送即可拿到第一筆的結果。
 */
public class IdempotencyInProgressException extends RuntimeException {

    public IdempotencyInProgressException(String idempotencyKey) {
        super("order with X-Idempotency-Key '" + idempotencyKey + "' is still being processed; retry with the same key");
    }
}
