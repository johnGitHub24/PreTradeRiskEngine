package com.trading.riskledger.hold;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Collections;

/**
 * 【職責】Redis Lua 原子預扣：同一段腳本內完成「檢查餘額＋凍結」。
 * 【技巧】
 * <ul>
 *   <li>Lua 在 Redis 單執行緒整段執行，消除先查後扣競態，避開 DB 行鎖熱點（HOLD-002／CONC-002）。</li>
 *   <li>金額以「整數最小單位」存（scale 4 → ×10⁴，例 500.0000 存 {@code 5000000}），扣減用 Redis 原生
 *       64 位元整數指令 {@code DECRBY}，不經 Lua 的 double 運算。</li>
 * </ul>
 * 【概念】Redis Lua 的數字是 double（約 15～16 位有效數字），舊版用 {@code tonumber}＋{@code tostring}
 * 算餘額，大額（≥ 1e10）且帶 4 位小數時會悄悄丟掉尾數（HOLD-003：12345678901.2345 連扣 3 次 0.0001
 * 得到 12345678901.234）。整數最小單位上限 9.2e18 → 金額 9.2e14，涵蓋 DECIMAL(18,4)。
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

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> holdScript;

    public RedisLuaAtomicHoldService(StringRedisTemplate redis) {
        this.redis = redis;
        this.holdScript = new DefaultRedisScript<>();
        this.holdScript.setScriptText(HOLD_SCRIPT);
        this.holdScript.setResultType(Long.class);
    }

    @Override
    public void initAvailable(Long tradingAccountId, BigDecimal amount) {
        redis.opsForValue().set(key(tradingAccountId), toMinorUnits(amount).toString());
    }

    @Override
    public boolean tryHold(Long tradingAccountId, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("hold amount must be positive: " + amount);
        }
        Long result = redis.execute(
                holdScript,
                Collections.singletonList(key(tradingAccountId)),
                toMinorUnits(amount).toString());
        return result != null && result == 1L;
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

    /** key 帶 {@code :minor} 後綴，避免讀到舊版以十進位字串存的值。 */
    private static String key(Long tradingAccountId) {
        return "hold:account:" + tradingAccountId + ":available:minor";
    }
}
