package com.trading.riskledger.hold;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.List;

/**
 * 【職責】Redis Lua 原子預扣：同一段腳本內完成「檢查餘額＋凍結」，以及「兌現憑證＋退回」。
 * 【技巧】
 * <ul>
 *   <li>Lua 在 Redis 單執行緒整段執行，消除先查後扣競態，避開 DB 行鎖熱點（HOLD-002／CONC-002）。</li>
 *   <li>金額以「整數最小單位」存（scale 4 → ×10⁴，例 500.0000 存 {@code 5000000}），扣減用 Redis 原生
 *       64 位元整數指令 {@code DECRBY}，不經 Lua 的 double 運算。</li>
 *   <li>帶憑證的預扣另在 Hash {@code hold:account:{id}:holds:minor} 記「holdRef → 最小單位金額」；
 *       退回腳本「HGET＋HDEL＋INCRBY」一次做完，同一張憑證只會被兌現一次（HOLD-004）。</li>
 * </ul>
 * 【概念】Redis Lua 的數字是 double（約 15～16 位有效數字），舊版用 {@code tonumber}＋{@code tostring}
 * 算餘額，大額（≥ 1e10）且帶 4 位小數時會悄悄丟掉尾數（HOLD-003：12345678901.2345 連扣 3 次 0.0001
 * 得到 12345678901.234）。整數最小單位上限 9.2e18 → 金額 9.2e14，涵蓋 DECIMAL(18,4)。
 * <p>Redis 額度不隨 DB 交易回滾，也不隨應用程式重啟消失：過帳失敗或程序崩潰時，只能靠憑證把錢退回
 * （補償見 {@code OrderService}，逾時回收見 {@code PendingOrderRecoveryService}）。
 */
@Service
@ConditionalOnProperty(prefix = "risk.hold", name = "mode", havingValue = "redis")
public class RedisLuaAtomicHoldService implements AtomicHoldService {

    /** 與 DB DECIMAL(18,4) 對齊的小數位數；Redis 內存的是 amount × 10^SCALE 的整數。 */
    static final int SCALE = 4;

    /**
     * KEYS[1]＝可用額度 key；ARGV[1]＝要預扣的最小單位整數（字串）。
     * 先 DECRBY，結果為負代表不夠 → INCRBY 還原並回 0；整段在 Redis 內原子執行，外界看不到中間的負值。
     */
    private static final String HOLD_SCRIPT = """
            local key = KEYS[1]
            if redis.call('EXISTS', key) == 0 then
              return 0
            end
            local after = redis.call('DECRBY', key, ARGV[1])
            if after < 0 then
              redis.call('INCRBY', key, ARGV[1])
              return 0
            end
            return 1
            """;

    /**
     * KEYS[1]＝可用額度；KEYS[2]＝憑證 Hash；ARGV[1]＝最小單位金額；ARGV[2]＝holdRef。
     * 憑證已存在 → 視為已扣、直接回 1；否則同 {@link #HOLD_SCRIPT} 扣減，成功才寫入憑證。
     */
    private static final String HOLD_WITH_REF_SCRIPT = """
            if redis.call('HEXISTS', KEYS[2], ARGV[2]) == 1 then
              return 1
            end
            if redis.call('EXISTS', KEYS[1]) == 0 then
              return 0
            end
            local after = redis.call('DECRBY', KEYS[1], ARGV[1])
            if after < 0 then
              redis.call('INCRBY', KEYS[1], ARGV[1])
              return 0
            end
            redis.call('HSET', KEYS[2], ARGV[2], ARGV[1])
            return 1
            """;

    /**
     * KEYS[1]＝可用額度；KEYS[2]＝憑證 Hash；ARGV[1]＝holdRef。
     * 讀到憑證才刪除並加回額度（回 1）；沒有憑證（從未預扣／已退／已結清）回 0。
     */
    private static final String RELEASE_SCRIPT = """
            local amount = redis.call('HGET', KEYS[2], ARGV[1])
            if not amount then
              return 0
            end
            redis.call('HDEL', KEYS[2], ARGV[1])
            redis.call('INCRBY', KEYS[1], amount)
            return 1
            """;

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> holdScript;
    private final DefaultRedisScript<Long> holdWithRefScript;
    private final DefaultRedisScript<Long> releaseScript;

    public RedisLuaAtomicHoldService(StringRedisTemplate redis) {
        this.redis = redis;
        this.holdScript = script(HOLD_SCRIPT);
        this.holdWithRefScript = script(HOLD_WITH_REF_SCRIPT);
        this.releaseScript = script(RELEASE_SCRIPT);
    }

    @Override
    public void initAvailable(Long tradingAccountId, BigDecimal amount) {
        redis.delete(holdsKey(tradingAccountId));
        redis.opsForValue().set(key(tradingAccountId), toMinorUnits(amount).toString());
    }

    @Override
    public boolean tryHold(Long tradingAccountId, BigDecimal amount) {
        requirePositive(amount);
        Long result = redis.execute(
                holdScript,
                Collections.singletonList(key(tradingAccountId)),
                toMinorUnits(amount).toString());
        return result != null && result == 1L;
    }

    @Override
    public boolean tryHold(Long tradingAccountId, String holdRef, BigDecimal amount) {
        requirePositive(amount);
        Long result = redis.execute(
                holdWithRefScript,
                List.of(key(tradingAccountId), holdsKey(tradingAccountId)),
                toMinorUnits(amount).toString(), holdRef);
        return result != null && result == 1L;
    }

    @Override
    public boolean releaseHold(Long tradingAccountId, String holdRef) {
        Long result = redis.execute(
                releaseScript,
                List.of(key(tradingAccountId), holdsKey(tradingAccountId)),
                holdRef);
        return result != null && result == 1L;
    }

    @Override
    public void settleHold(Long tradingAccountId, String holdRef) {
        redis.opsForHash().delete(holdsKey(tradingAccountId), holdRef);
    }

    @Override
    public BigDecimal getAvailable(Long tradingAccountId) {
        String v = redis.opsForValue().get(key(tradingAccountId));
        return v == null ? BigDecimal.ZERO.setScale(SCALE) : new BigDecimal(new BigInteger(v), SCALE);
    }

    /**
     * 金額 → 最小單位整數；超過 4 位小數直接拒絕，不默默四捨五入（金額不可被系統改動）。
     */
    static BigInteger toMinorUnits(BigDecimal amount) {
        try {
            return amount.setScale(SCALE, RoundingMode.UNNECESSARY).unscaledValue();
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("amount has more than " + SCALE + " decimal places: " + amount, ex);
        }
    }

    private static void requirePositive(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("hold amount must be positive: " + amount);
        }
    }

    private static DefaultRedisScript<Long> script(String text) {
        DefaultRedisScript<Long> s = new DefaultRedisScript<>();
        s.setScriptText(text);
        s.setResultType(Long.class);
        return s;
    }

    /** key 帶 {@code :minor} 後綴，避免讀到舊版以十進位字串存的值。 */
    private static String key(Long tradingAccountId) {
        return "hold:account:" + tradingAccountId + ":available:minor";
    }

    /** 未結預扣憑證 Hash：field＝holdRef（下單冪等鍵），value＝最小單位金額。 */
    private static String holdsKey(Long tradingAccountId) {
        return "hold:account:" + tradingAccountId + ":holds:minor";
    }
}
