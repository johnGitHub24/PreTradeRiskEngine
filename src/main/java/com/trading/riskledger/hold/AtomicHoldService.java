package com.trading.riskledger.hold;

import java.math.BigDecimal;

/**
 * 【職責】帳戶可用額度原子預扣／查詢／初始化。
 * 【概念】檢查與扣減必須同一步驟，避免先查後扣競態。
 */
public interface AtomicHoldService {

    /**
     * 初始化（或重置）帳戶可用額度。
     */
    void initAvailable(Long tradingAccountId, BigDecimal amount);

    /**
     * 原子預扣：足夠則扣減並回傳 true；否則 false。
     */
    boolean tryHold(Long tradingAccountId, BigDecimal amount);

    /**
     * 查詢目前可用額度。
     */
    BigDecimal getAvailable(Long tradingAccountId);
}
