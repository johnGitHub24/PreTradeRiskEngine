package com.trading.riskledger.support;

import com.trading.riskledger.hold.AtomicHoldService;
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
 * 【職責】HOLD-004 的共用斷言：任何 {@link AtomicHoldService} 實作（memory／redis）都要守的「憑證只兌現一次」契約。
 * <p>【技巧】兩個實作的單元測試呼叫同一段斷言、讀同一份 fixture，契約只寫一次；
 * 併發退回用 ready／start 兩個 latch 讓多條執行緒同一瞬間搶同一張憑證。
 * <p>【概念】補償（過帳失敗）與逾時回收（中途崩潰）可能對同一筆預扣各退一次；
 * 退回必須「查憑證＋刪憑證＋加回額度」一步完成，第二次以後一律是空操作。
 */
public final class HoldRefContract {

    private HoldRefContract() {
    }

    /**
     * 依 {@code hold/HOLD-004.json} 驗證預扣憑證的退回／結清語意。
     */
    public static void verify(AtomicHoldService hold, JsonNode fx) throws Exception {
        long accountId = fx.get("accountId").asLong();
        String ref = fx.get("holdRef").asText();
        BigDecimal amount = RiskTestFixtures.decimal(fx, "holdAmount");
        hold.initAvailable(accountId, RiskTestFixtures.decimal(fx, "initialAvailable"));

        // (1) 帶憑證預扣；同憑證再扣一次不會扣第二次
        assertThat(hold.tryHold(accountId, ref, amount)).isTrue();
        assertThat(hold.tryHold(accountId, ref, amount)).isTrue();
        assertThat(hold.getAvailable(accountId)).isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAfterHold"));

        // (2) 循序退回多次：只有第一次真的退
        int released = 0;
        for (int i = 0; i < fx.get("releaseAttempts").asInt(); i++) {
            if (hold.releaseHold(accountId, ref)) {
                released++;
            }
        }
        assertThat(released).isEqualTo(1);
        assertThat(hold.getAvailable(accountId)).isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAfterRelease"));

        // (3) 再扣一次後，多條執行緒同時退同一張憑證：恰一條成功
        assertThat(hold.tryHold(accountId, ref, amount)).isTrue();
        int threads = fx.get("concurrentReleasers").asInt();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return hold.releaseHold(accountId, ref);
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            int winners = 0;
            for (Future<Boolean> f : futures) {
                if (f.get(30, TimeUnit.SECONDS)) {
                    winners++;
                }
            }
            assertThat(winners).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(hold.getAvailable(accountId)).isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAfterRelease"));

        // (4) 結清後的憑證不能再退（成交的錢已經花掉）
        String settledRef = fx.get("settledRef").asText();
        assertThat(hold.tryHold(accountId, settledRef, amount)).isTrue();
        hold.settleHold(accountId, settledRef);
        assertThat(hold.releaseHold(accountId, settledRef)).isFalse();
        assertThat(hold.getAvailable(accountId)).isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAfterSettle"));

        // (5) 從未預扣過的憑證退回是空操作（崩潰發生在預扣之前）
        assertThat(hold.releaseHold(accountId, "never-held-" + ref)).isFalse();
        assertThat(hold.getAvailable(accountId)).isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAfterSettle"));
    }
}
