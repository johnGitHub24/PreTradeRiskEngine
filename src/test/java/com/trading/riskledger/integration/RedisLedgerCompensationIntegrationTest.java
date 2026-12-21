package com.trading.riskledger.integration;

import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.hold.RedisLuaAtomicHoldService;
import com.trading.riskledger.support.EmbeddedRedis;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 【職責】LEDGER-002（{@code risk.hold.mode=redis}）：過帳失敗時 Redis 預扣被 Lua 退回腳本還原。
 * <p>【技巧】與 CONC-002 相同，{@link DynamicPropertySource} 先起內嵌 redis-server 再把埠交給 Spring。
 * <p>【成對】LEDGER-002 ↔ {@code OrderServiceCompensationTest}；memory 版見 {@link LedgerCompensationIntegrationTest}。
 */
@SpringBootTest(properties = "risk.hold.mode=redis")
@Tag("integration")
@DisplayName("Ledger failure compensation integration, redis hold (LEDGER-002)")
class RedisLedgerCompensationIntegrationTest extends LedgerCompensationScenario {

    private static EmbeddedRedis redis;

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        if (redis == null) {
            redis = EmbeddedRedis.start();
        }
        registry.add("spring.data.redis.host", () -> "127.0.0.1");
        registry.add("spring.data.redis.port", redis::port);
    }

    @AfterAll
    static void stopRedis() {
        if (redis != null) {
            redis.close();
            redis = null;
        }
    }

    @Override
    protected Class<? extends AtomicHoldService> expectedHoldImpl() {
        return RedisLuaAtomicHoldService.class;
    }
}
