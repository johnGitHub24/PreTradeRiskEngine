package com.trading.riskledger.hold;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Collections;

/**
 * 【職責】Redis Lua 原子預扣：同腳本內完成「檢查餘額 + 凍結」。
 * 【技巧】Lua 在 Redis 單執行緒執行，消除先查後扣競態，避開 DB 行鎖熱點。
 * 【概念】熱路徑額度在 Redis；成交後再落地 PostgreSQL 雙式記帳。
 */
@Service
@ConditionalOnProperty(prefix = "risk.hold", name = "mode", havingValue = "redis")
public class RedisLuaAtomicHoldService implements AtomicHoldService {

    private static final String HOLD_SCRIPT = """
            local key = KEYS[1]
            local need = tonumber(ARGV[1])
            local bal = tonumber(redis.call('GET', key) or '0')
            if bal < need then
              return 0
            end
            redis.call('SET', key, tostring(bal - need))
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
        redis.opsForValue().set(key(tradingAccountId), amount.toPlainString());
    }

    @Override
    public boolean tryHold(Long tradingAccountId, BigDecimal amount) {
        Long result = redis.execute(
                holdScript,
                Collections.singletonList(key(tradingAccountId)),
                amount.toPlainString());
        return result != null && result == 1L;
    }

    @Override
    public BigDecimal getAvailable(Long tradingAccountId) {
        String v = redis.opsForValue().get(key(tradingAccountId));
        return v == null ? BigDecimal.ZERO : new BigDecimal(v);
    }

    private static String key(Long tradingAccountId) {
        return "hold:account:" + tradingAccountId + ":available";
    }
}
