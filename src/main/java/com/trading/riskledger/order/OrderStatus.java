package com.trading.riskledger.order;

/**
 * 【職責】訂單終態／過程狀態。
 * 【概念】PENDING＝佔鍵中：下單先用短交易寫入 PENDING 佔住冪等鍵（唯一索引），緊接著第二個交易改成
 * FILLED 或 REJECTED。查單可能在毫秒級空窗看到 PENDING；快照只數 FILLED／REJECTED。
 */
public enum OrderStatus {
    PENDING,
    FILLED,
    REJECTED
}
