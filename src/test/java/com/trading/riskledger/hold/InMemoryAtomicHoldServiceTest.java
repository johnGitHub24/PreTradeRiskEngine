package com.trading.riskledger.hold;

import com.trading.riskledger.support.HoldRefContract;
import com.trading.riskledger.support.RiskTestFixtures;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Case HOLD-001：原子預扣在併發下不超賣；HOLD-004：預扣憑證退回冪等。
 */
class InMemoryAtomicHoldServiceTest {

    @Test
    void concurrentHoldsNeverOverdraw() throws Exception {
        InMemoryAtomicHoldService hold = new InMemoryAtomicHoldService();
        hold.initAvailable(1L, new BigDecimal("10000"));

        int threads = 50;
        BigDecimal each = new BigDecimal("500");
        ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger success = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    if (hold.tryHold(1L, each)) {
                        success.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        done.await();
        pool.shutdown();

        assertEquals(20, success.get());
        assertEquals(0, hold.getAvailable(1L).compareTo(BigDecimal.ZERO));
        assertTrue(hold.getAvailable(1L).signum() == 0);
    }

    /**
     * Case HOLD-004（memory）：預扣憑證只兌現一次；與 Redis 版共用 {@link HoldRefContract}。
     */
    @Test
    void hold004_releaseByRefIsIdempotent() throws Exception {
        HoldRefContract.verify(new InMemoryAtomicHoldService(), RiskTestFixtures.load("hold", "HOLD-004"));
    }
}
