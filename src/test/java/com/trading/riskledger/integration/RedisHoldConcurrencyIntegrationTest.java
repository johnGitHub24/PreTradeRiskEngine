package com.trading.riskledger.integration;

import com.trading.riskledger.account.AccountBootstrapService;
import com.trading.riskledger.account.TradingAccount;
import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.hold.RedisLuaAtomicHoldService;
import com.trading.riskledger.ledger.JournalEntryRepository;
import com.trading.riskledger.ledger.LedgerLineRepository;
import com.trading.riskledger.order.OrderRecordRepository;
import com.trading.riskledger.order.OrderService;
import com.trading.riskledger.order.OrderSide;
import com.trading.riskledger.order.dto.OrderRequest;
import com.trading.riskledger.risk.RiskRejectedException;
import com.trading.riskledger.support.AccountBook;
import com.trading.riskledger.support.EmbeddedRedis;
import com.trading.riskledger.support.RiskTestFixtures;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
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
 * 【職責】CONC-002：{@code risk.hold.mode=redis} 時，同帳戶併發下單不超額，且雙式記帳平衡
 * （EOS {@code testing.md} §風險情境測試 · Concurrency）。
 * <p>【技巧】{@link DynamicPropertySource} 先啟動內嵌 redis-server 再把埠塞給 {@code spring.data.redis.port}，
 * Spring context 就會載入 {@link RedisLuaAtomicHoldService} 而非記憶體版；ready／start 兩個 latch 讓 50 筆同時進風控鏈。
 * <p>【概念】CONC-001 只驗 memory 模式；本案補上正式部署（docker profile）實際走的 Redis Lua 路徑。
 * 斷言看 DB 與 Redis 終態（訂單筆數、可用額度、本帳戶分錄借貸），不只看例外次數。
 * <p>【成對】HOLD-002（{@code RedisLuaAtomicHoldServiceTest}）。
 */
@SpringBootTest(properties = "risk.hold.mode=redis")
@Tag("integration")
@DisplayName("Redis hold concurrency integration (CONC-002)")
class RedisHoldConcurrencyIntegrationTest {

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

    @Autowired
    private AccountBootstrapService accountBootstrapService;
    @Autowired
    private OrderService orderService;
    @Autowired
    private AtomicHoldService atomicHoldService;
    @Autowired
    private OrderRecordRepository orderRecordRepository;
    @Autowired
    private JournalEntryRepository journalEntryRepository;
    @Autowired
    private LedgerLineRepository ledgerLineRepository;

    @Test
    @DisplayName("CONC-002: redis mode, 50 x 500 against 10000 → 20 FILLED / 30 REJECTED, available 0, ledger balanced")
    void conc002_redisHoldNeverOverdrawsUnderConcurrency() throws Exception {
        JsonNode fx = RiskTestFixtures.load("order", "CONC-002");
        assertThat(atomicHoldService).isInstanceOf(RedisLuaAtomicHoldService.class);

        TradingAccount account = accountBootstrapService.openWithFunds(
                fx.get("accountCodePrefix").asText() + UUID.randomUUID().toString().substring(0, 8),
                "CONC-002 Redis",
                RiskTestFixtures.decimal(fx, "initialFunds"));
        OrderRequest req = new OrderRequest(account.getId(), fx.get("symbol").asText(), OrderSide.BUY,
                RiskTestFixtures.decimal(fx, "quantity"), RiskTestFixtures.decimal(fx, "price"));
        int threads = fx.get("threads").asInt();

        // When：50 條執行緒就位後同時下單，每筆不同冪等鍵
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                final String key = "conc2-" + account.getId() + "-" + i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        orderService.placeOrder(req, key);
                        return true;
                    } catch (RiskRejectedException ex) {
                        return false;
                    }
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            int filled = 0;
            int rejected = 0;
            for (Future<Boolean> f : futures) {
                if (f.get(60, TimeUnit.SECONDS)) {
                    filled++;
                } else {
                    rejected++;
                }
            }

            // Then：回應、DB、Redis、帳本四邊一致
            assertThat(filled).isEqualTo(fx.get("expectedFilled").asInt());
            assertThat(rejected).isEqualTo(fx.get("expectedRejected").asInt());
            assertThat(atomicHoldService.getAvailable(account.getId()))
                    .isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailable"));

            AccountBook book = AccountBook.of(account.getId(), orderRecordRepository, journalEntryRepository, ledgerLineRepository);
            assertThat(book.filled()).isEqualTo(fx.get("expectedFilled").asLong());
            assertThat(book.rejected()).isEqualTo(fx.get("expectedRejected").asLong());
            assertThat(book.journals()).isEqualTo(fx.get("expectedCashDebitLines").asLong());
            BigDecimal spent = RiskTestFixtures.decimal(fx, "price").multiply(BigDecimal.valueOf(fx.get("expectedFilled").asLong()));
            assertThat(book.fillDebitSum()).isEqualByComparingTo(spent);
            assertThat(book.fillCreditSum()).isEqualByComparingTo(spent);
            assertThat(ledgerLineRepository.sumAllDebits()).isEqualByComparingTo(ledgerLineRepository.sumAllCredits());
        } finally {
            pool.shutdownNow();
        }
    }
}
