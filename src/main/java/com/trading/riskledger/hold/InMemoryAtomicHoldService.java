package com.trading.riskledger.hold;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 【職責】進程內原子預扣（模擬 Redis Lua 語意，供 check／本機免 Docker）。
 * 【技巧】
 * <ul>
 *   <li>ConcurrentHashMap.compute 保證檢查與扣減不可插隊。</li>
 *   <li>預扣憑證（holdRef → 帳戶＋金額）的新增、兌現、刪除都在「該帳戶那一格的 compute」裡做，
 *       與扣減／加回共用同一把格鎖：同一張憑證併發退回時，只有第一個看得到它（HOLD-004）。</li>
 * </ul>
 * 【概念】與 RedisLuaAtomicHoldService 契約相同，方便切換而不改規則鏈。進程重啟時額度與憑證一起消失，
 * 由開戶／種子重新 {@link #initAvailable}；此時逾時回收退回的是空操作，不會多退。
 */
@Service
@ConditionalOnProperty(prefix = "risk.hold", name = "mode", havingValue = "memory", matchIfMissing = true)
public class InMemoryAtomicHoldService implements AtomicHoldService {

    private final ConcurrentHashMap<Long, BigDecimal> available = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Held> holds = new ConcurrentHashMap<>();

    @Override
    public void initAvailable(Long tradingAccountId, BigDecimal amount) {
        available.compute(tradingAccountId, (id, bal) -> {
            holds.values().removeIf(h -> h.tradingAccountId().equals(id));
            return amount;
        });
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
    public boolean tryHold(Long tradingAccountId, String holdRef, BigDecimal amount) {
        final boolean[] ok = {false};
        available.compute(tradingAccountId, (id, bal) -> {
            BigDecimal current = bal == null ? BigDecimal.ZERO : bal;
            if (holds.containsKey(holdRef)) {
                ok[0] = true;
                return current;
            }
            if (current.compareTo(amount) >= 0) {
                holds.put(holdRef, new Held(id, amount));
                ok[0] = true;
                return current.subtract(amount);
            }
            return current;
        });
        return ok[0];
    }

    @Override
    public boolean releaseHold(Long tradingAccountId, String holdRef) {
        final boolean[] released = {false};
        available.computeIfPresent(tradingAccountId, (id, bal) -> {
            Held held = holds.get(holdRef);
            if (held == null || !held.tradingAccountId().equals(id)) {
                return bal;
            }
            holds.remove(holdRef);
            released[0] = true;
            return bal.add(held.amount());
        });
        return released[0];
    }

    @Override
    public void settleHold(Long tradingAccountId, String holdRef) {
        available.computeIfPresent(tradingAccountId, (id, bal) -> {
            holds.computeIfPresent(holdRef, (ref, held) -> held.tradingAccountId().equals(id) ? null : held);
            return bal;
        });
    }

    @Override
    public BigDecimal getAvailable(Long tradingAccountId) {
        return available.getOrDefault(tradingAccountId, BigDecimal.ZERO);
    }

    /** 一張未結的預扣憑證：屬於哪個帳戶、扣了多少。 */
    private record Held(Long tradingAccountId, BigDecimal amount) {
    }
}
