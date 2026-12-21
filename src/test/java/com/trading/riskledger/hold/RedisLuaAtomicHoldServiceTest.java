package com.trading.riskledger.hold;

import com.trading.riskledger.support.EmbeddedRedis;
import com.trading.riskledger.support.HoldRefContract;
import com.trading.riskledger.support.RiskTestFixtures;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 【職責】{@link RedisLuaAtomicHoldService} 單元層（EOS {@code testing.md} §風險情境測試 · Concurrency）。
 * <p>【技巧】不起 Spring context，只用 Lettuce 連一個真的內嵌 redis-server（{@link EmbeddedRedis}）；
 * 併發用「ready／start」兩個 {@link CountDownLatch} 當起跑槍，讓 50 條執行緒在同一瞬間打 Lua 腳本。
 * <p>【概念】Lua 腳本在 Redis 單執行緒裡整段執行，「檢查餘額＋扣減」中間不會被插隊；
 * 但腳本內的數字是 double，金額若不以整數最小單位存，會在大額時悄悄丟掉小數位（HOLD-003）。
 * <p>【成對】HOLD-002 ↔ CONC-002（{@code RedisHoldConcurrencyIntegrationTest}）；
 * HOLD-003 unit-layer-only：精度只取決於本類別的腳本與序列化，整合層走的是同一個方法，再測一次不增加覆蓋。
 * HOLD-004 與 memory 版共用 {@link HoldRefContract}；整合層由 LEDGER-002（redis）走同一退回腳本。
 */
@DisplayName("Redis Lua atomic hold (HOLD-002/003/004)")
class RedisLuaAtomicHoldServiceTest {

    private static EmbeddedRedis redis;
    private static LettuceConnectionFactory connectionFactory;
    private static RedisLuaAtomicHoldService holdService;

    @BeforeAll
    static void startRedis() {
        redis = EmbeddedRedis.start();
        connectionFactory = new LettuceConnectionFactory(new RedisStandaloneConfiguration("127.0.0.1", redis.port()));
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();
        StringRedisTemplate template = new StringRedisTemplate(connectionFactory);
        template.afterPropertiesSet();
        holdService = new RedisLuaAtomicHoldService(template);
    }

    @AfterAll
    static void stopRedis() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
        if (redis != null) {
            redis.close();
        }
    }

    @Test
    @DisplayName("HOLD-002: 50 concurrent holds of 500 against 10000 on Redis → exactly 20 succeed, available 0")
    void hold002_concurrentHoldsNeverOverdraw() throws Exception {
        JsonNode fx = RiskTestFixtures.load("hold", "HOLD-002");
        long accountId = fx.get("accountId").asLong();
        int threads = fx.get("threads").asInt();
        BigDecimal each = RiskTestFixtures.decimal(fx, "holdAmount");
        holdService.initAvailable(accountId, RiskTestFixtures.decimal(fx, "initialAvailable"));

        // When：全部執行緒就位後同時起跑
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return holdService.tryHold(accountId, each);
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            int success = 0;
            for (Future<Boolean> f : futures) {
                if (f.get(30, TimeUnit.SECONDS)) {
                    success++;
                }
            }

            // Then：成功筆數剛好用完額度，不多扣也不少扣
            assertThat(success).isEqualTo(fx.get("expectedSuccess").asInt());
            assertThat(holdService.getAvailable(accountId))
                    .isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailable"));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("HOLD-003: large balance with 4 decimals is held exactly (no floating-point drift) and never overdrawn")
    void hold003_largeDecimalBalanceStaysExact() {
        JsonNode fx = RiskTestFixtures.load("hold", "HOLD-003");
        long accountId = fx.get("accountId").asLong();
        BigDecimal amount = RiskTestFixtures.decimal(fx, "holdAmount");
        holdService.initAvailable(accountId, RiskTestFixtures.decimal(fx, "initialAvailable"));

        for (int i = 0; i < fx.get("holds").asInt(); i++) {
            assertThat(holdService.tryHold(accountId, amount)).isTrue();
        }

        BigDecimal expected = RiskTestFixtures.decimal(fx, "expectedAvailable");
        assertThat(holdService.getAvailable(accountId)).isEqualByComparingTo(expected);
        // 比可用額度多 0.0001 必須被擋，且額度保持原值
        assertThat(holdService.tryHold(accountId, RiskTestFixtures.decimal(fx, "overdraftAmount"))).isFalse();
        assertThat(holdService.getAvailable(accountId)).isEqualByComparingTo(expected);
        // 剛好等於可用額度可以扣光
        assertThat(holdService.tryHold(accountId, expected)).isTrue();
        assertThat(holdService.getAvailable(accountId)).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("HOLD-004: hold by ref is released exactly once (sequential, concurrent, after settle, never held)")
    void hold004_releaseByRefIsIdempotent() throws Exception {
        HoldRefContract.verify(holdService, RiskTestFixtures.load("hold", "HOLD-004"));
    }
}
