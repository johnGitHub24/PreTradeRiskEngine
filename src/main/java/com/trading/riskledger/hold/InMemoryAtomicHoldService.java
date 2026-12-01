package com.trading.riskledger.hold;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 【職責】進程內原子預扣（模擬 Redis Lua 語意，供 check／本機免 Docker）。
 * 【技巧】ConcurrentHashMap.compute 保證檢查與扣減不可插隊。
 * 【概念】與 RedisLuaAtomicHoldService 契約相同，方便切換而不改規則鏈。
 */
@Service
@ConditionalOnProperty(prefix = "risk.hold", name = "mode", havingValue = "memory", matchIfMissing = true)
public class InMemoryAtomicHoldService implements AtomicHoldService {

    private final ConcurrentHashMap<Long, BigDecimal> available = new ConcurrentHashMap<>();

    @Override
    public void initAvailable(Long tradingAccountId, BigDecimal amount) {
        available.put(tradingAccountId, amount);
    }

    @Override
    public boolean tryHold(Long tradingAccountId, BigDecimal amount) {
        final boolean[] ok = {false};
        available.compute(tradingAccountId, (id, bal) -> {
            BigDecimal current = bal == null ? BigDecimal.ZERO : bal;
            if (current.compareTo(amount) >= 0) {
                ok[0] = true;
                return current.subtract(amount);
            }
            return current;
        });
        return ok[0];
    }

    @Override
    public BigDecimal getAvailable(Long tradingAccountId) {
        return available.getOrDefault(tradingAccountId, BigDecimal.ZERO);
    }
}
