package com.trading.riskledger.integration;

import com.trading.riskledger.account.AccountBootstrapService;
import com.trading.riskledger.account.TradingAccount;
import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.order.OrderRecord;
import com.trading.riskledger.order.OrderRecordRepository;
import com.trading.riskledger.order.OrderSide;
import com.trading.riskledger.order.OrderStatus;
import com.trading.riskledger.order.PendingOrderRecoveryService;
import com.trading.riskledger.support.RiskTestFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 【職責】HOLD-005 整合層：中途崩潰留下的 PENDING 由回收服務收尾——退回預扣、標 {@code R_PENDING_TIMEOUT}。
 * <p>【技巧】直接寫入「建立時間在 10 分鐘前」的 PENDING 列並以冪等鍵為憑證預扣，等同程序在過帳前被砍；
 * 多條執行緒同時清掃（ready／start 兩個 latch），驗證真 H2 的 {@code SELECT … FOR UPDATE} 讓每張單只被收一次。
 * 測試設定 {@code risk.recovery.enabled=false} 關掉排程，由測試手動觸發，避免排程搶先收掉。
 * <p>【概念】回收只碰「逾時且鎖到時仍是 PENDING」的單：未逾時的 PENDING 可能正在處理，一律不動。
 * <p>【成對】HOLD-005 ↔ {@code PendingOrderRecoveryServiceTest}。
 */
@SpringBootTest
@Tag("integration")
@DisplayName("Stale PENDING recovery integration (HOLD-005)")
class PendingOrderRecoveryIntegrationTest {

    @Autowired
    private AccountBootstrapService accountBootstrapService;
    @Autowired
    private AtomicHoldService atomicHoldService;
    @Autowired
    private OrderRecordRepository orderRecordRepository;
    @Autowired
    private PendingOrderRecoveryService recoveryService;

    @Test
    @DisplayName("HOLD-005: stale PENDING (with/without hold) recovered once under concurrent sweeps; fresh PENDING untouched; rerun no-op")
    void hold005_staleTimeoutPendingReleasedOnce() throws Exception {
        JsonNode fx = RiskTestFixtures.load("order", "HOLD-005");
        BigDecimal amount = RiskTestFixtures.decimal(fx, "holdAmount");
        TradingAccount account = accountBootstrapService.openWithFunds(
                fx.get("accountCodePrefix").asText() + UUID.randomUUID().toString().substring(0, 8),
                "HOLD-005",
                RiskTestFixtures.decimal(fx, "initialFunds"));
        Long accountId = account.getId();
        Instant staleAt = Instant.now().minusSeconds(fx.get("staleAgeSeconds").asLong());

        // Given：崩潰在預扣之後（有憑證）、崩潰在預扣之前（無憑證）、以及一筆剛建立仍在處理中的單
        String staleKey = "h5-stale-" + accountId;
        String noHoldKey = "h5-nohold-" + accountId;
        String freshKey = "h5-fresh-" + accountId;
        Long staleId = seedPending(fx, accountId, staleKey, staleAt);
        assertThat(atomicHoldService.tryHold(accountId, staleKey, amount)).isTrue();
        Long noHoldId = seedPending(fx, accountId, noHoldKey, staleAt);
        Long freshId = seedPending(fx, accountId, freshKey, Instant.now());
        assertThat(atomicHoldService.tryHold(accountId, freshKey, amount)).isTrue();
        assertThat(atomicHoldService.getAvailable(accountId))
                .isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailableBeforeRecovery"));

        // When：多條執行緒同時清掃
        int sweepers = fx.get("concurrentSweepers").asInt();
        ExecutorService pool = Executors.newFixedThreadPool(sweepers);
        CountDownLatch ready = new CountDownLatch(sweepers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        int recovered = 0;
        try {
            for (int i = 0; i < sweepers; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return recoveryService.recoverStalePending();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<Integer> f : futures) {
                recovered += f.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        // Then：兩筆逾時單各被收一次；只退有憑證的那 500；處理中的單與它的預扣不動
        assertThat(recovered).isEqualTo(fx.get("expectedRecovered").asInt());
        OrderRecord stale = orderRecordRepository.findById(staleId).orElseThrow();
        OrderRecord noHold = orderRecordRepository.findById(noHoldId).orElseThrow();
        OrderRecord fresh = orderRecordRepository.findById(freshId).orElseThrow();
        assertThat(stale.getStatus()).isEqualTo(OrderStatus.REJECTED);
        assertThat(stale.getRejectCode()).isEqualTo(fx.get("expectedRejectCode").asText());
        assertThat(noHold.getStatus()).isEqualTo(OrderStatus.REJECTED);
        assertThat(noHold.getRejectCode()).isEqualTo(fx.get("expectedRejectCode").asText());
        assertThat(fresh.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(atomicHoldService.getAvailable(accountId))
                .isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailableAfterRecovery"));

        // When／Then：重跑一次 → 沒有可收的單、額度不變
        assertThat(recoveryService.recoverStalePending()).isZero();
        assertThat(atomicHoldService.getAvailable(accountId))
                .isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailableAfterRecovery"));

        // 收尾：處理中的那筆由測試自己退掉，不留給同 context 的其他測試
        atomicHoldService.releaseHold(accountId, freshKey);
        orderRecordRepository.findById(freshId).ifPresent(o -> {
            o.markRejected("TEST_CLEANUP", "HOLD-005 fixture cleanup");
            orderRecordRepository.saveAndFlush(o);
        });
    }

    private Long seedPending(JsonNode fx, Long accountId, String key, Instant createdAt) {
        BigDecimal quantity = RiskTestFixtures.decimal(fx, "quantity");
        BigDecimal price = RiskTestFixtures.decimal(fx, "price");
        OrderRecord o = OrderRecord.pending(accountId, key, fx.get("symbol").asText(), OrderSide.BUY,
                quantity, price, quantity.multiply(price));
        o.setCreatedAt(createdAt);
        return orderRecordRepository.saveAndFlush(o).getId();
    }
}
