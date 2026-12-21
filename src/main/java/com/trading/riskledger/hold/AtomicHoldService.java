package com.trading.riskledger.hold;

import java.math.BigDecimal;

/**
 * 【職責】帳戶可用額度原子預扣／退回／查詢／初始化。
 * <p>【技巧】下單走「帶 holdRef 的預扣」：每筆預扣以冪等鍵當憑證記一筆，退回時憑證只能兌現一次，
 * 所以補償（過帳失敗）與逾時回收（中途崩潰）重複執行、或兩者同時執行，都只會退一次錢。
 * <p>【概念】檢查與扣減必須同一步驟，避免先查後扣競態；退回同理——「查憑證＋刪憑證＋加回額度」同一步驟。
 */
public interface AtomicHoldService {

    /**
     * 初始化（或重置）帳戶可用額度；同時清掉該帳戶所有未結預扣憑證（重置後舊憑證已無意義）。
     */
    void initAvailable(Long tradingAccountId, BigDecimal amount);

    /**
     * 原子預扣（不留憑證）：足夠則扣減並回傳 true；否則 false。
     */
    boolean tryHold(Long tradingAccountId, BigDecimal amount);

    /**
     * 原子預扣並以 {@code holdRef} 記下憑證，之後可用 {@link #releaseHold} 退回。
     * <p>同一 {@code holdRef} 已有憑證時直接回 true、不再扣第二次。
     *
     * @param holdRef 預扣憑證（下單用冪等鍵，全域唯一）
     * @return 足夠且已扣（或先前已扣）→ true；不足 → false
     */
    boolean tryHold(Long tradingAccountId, String holdRef, BigDecimal amount);

    /**
     * 退回 {@code holdRef} 對應的預扣金額並刪除憑證（冪等）。
     *
     * @return 本次真的退回 → true；憑證不存在（從未預扣、已退回或已結清）→ false
     */
    boolean releaseHold(Long tradingAccountId, String holdRef);

    /**
     * 結清憑證：成交已過帳，預扣金額轉為實際花費，只刪憑證、不退回額度（冪等）。
     */
    void settleHold(Long tradingAccountId, String holdRef);

    /**
     * 查詢目前可用額度。
     */
    BigDecimal getAvailable(Long tradingAccountId);
}
