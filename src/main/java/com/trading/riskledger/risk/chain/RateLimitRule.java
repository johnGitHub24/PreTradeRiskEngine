package com.trading.riskledger.risk.chain;

import com.trading.riskledger.config.RiskProperties;
import com.trading.riskledger.risk.RiskContext;
import com.trading.riskledger.risk.RiskRejectedException;
import com.trading.riskledger.risk.RiskRule;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 【職責】每帳戶滑動視窗頻率限制（簡化 Token Bucket／固定窗）。
 * 【技巧】進程內 Deque 記錄 1 秒內時間戳；docker 可再換 Redis INCR+EXPIRE。
 * 【概念】高頻異常下單必須在撮合前被削峰。
 */
@Component
@Order(3)
public class RateLimitRule implements RiskRule {

    public static final String CODE = "R_RATE_LIMIT";

    private final RiskProperties properties;
    private final Map<Long, Deque<Long>> windows = new ConcurrentHashMap<>();

    public RateLimitRule(RiskProperties properties) {
        this.properties = properties;
    }

    @Override
    public void check(RiskContext context) {
        int limit = properties.getRateLimit().getPerSecond();
        long now = System.currentTimeMillis();
        Deque<Long> q = windows.computeIfAbsent(context.tradingAccountId(), id -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() >= 1000L) {
                q.pollFirst();
            }
            if (q.size() >= limit) {
                throw new RiskRejectedException(CODE, "rate limit exceeded: " + limit + "/s");
            }
            q.addLast(now);
        }
    }
}
