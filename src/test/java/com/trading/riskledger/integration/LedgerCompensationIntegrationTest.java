package com.trading.riskledger.integration;

import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.hold.InMemoryAtomicHoldService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 【職責】LEDGER-002（{@code risk.hold.mode=memory}）：過帳失敗時記憶體預扣被退回。
 * <p>【成對】LEDGER-002 ↔ {@code OrderServiceCompensationTest}；Redis 版見 {@link RedisLedgerCompensationIntegrationTest}。
 */
@SpringBootTest
@Tag("integration")
@DisplayName("Ledger failure compensation integration, memory hold (LEDGER-002)")
class LedgerCompensationIntegrationTest extends LedgerCompensationScenario {

    @Override
    protected Class<? extends AtomicHoldService> expectedHoldImpl() {
        return InMemoryAtomicHoldService.class;
    }
}
