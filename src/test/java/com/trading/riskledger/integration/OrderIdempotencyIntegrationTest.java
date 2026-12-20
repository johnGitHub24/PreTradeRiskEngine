package com.trading.riskledger.integration;

import com.trading.riskledger.account.AccountBootstrapService;
import com.trading.riskledger.account.TradingAccount;
import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.ledger.JournalEntryRepository;
import com.trading.riskledger.ledger.LedgerLineRepository;
import com.trading.riskledger.order.OrderRecordRepository;
import com.trading.riskledger.support.AccountBook;
import com.trading.riskledger.support.RiskTestFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 【職責】Idempotency 情境（EOS {@code testing.md} §風險情境測試）：同一個 {@code X-Idempotency-Key}
 * 重送／併發送，只建一張單、只預扣一次、只過帳一張分錄。
 * <p>【技巧】除了比對回應 orderId，還直接查可用額度、本帳戶訂單筆數與 journal／ledger_line，
 * 證明「錢沒有被動第二次」而不只是「回了一樣的字」；併發案用 ready／start 兩個 latch 同時開火，並逐筆確認沒有 5xx。
 * <p>【成對】IDEM-001／IDEM-002 ↔ {@code OrderServiceIdempotencyTest}（同 Case ID）；
 * 唯一索引真的擋下第二筆只在真 DB 成立，單元層以 Mockito 模擬撞索引的分支。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Tag("integration")
@DisplayName("Order idempotency integration (IDEM)")
class OrderIdempotencyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private AccountBootstrapService accountBootstrapService;
    @Autowired
    private AtomicHoldService atomicHoldService;
    @Autowired
    private OrderRecordRepository orderRecordRepository;
    @Autowired
    private JournalEntryRepository journalEntryRepository;
    @Autowired
    private LedgerLineRepository ledgerLineRepository;

    @Test
    @DisplayName("IDEM-001: same key sent twice → same orderId, held once, one order, one journal")
    void idem001_sequentialReplayChargesOnce() throws Exception {
        JsonNode fx = RiskTestFixtures.load("order", "IDEM-001");
        TradingAccount account = openAccount(fx);
        String key = "idem1-" + account.getId();

        List<JsonNode> responses = new ArrayList<>();
        for (int i = 0; i < fx.get("sends").asInt(); i++) {
            MockHttpServletResponse res = place(account, fx, key);
            assertThat(res.getStatus()).isEqualTo(201);
            responses.add(objectMapper.readTree(res.getContentAsString()));
        }

        Set<Long> orderIds = responses.stream().map(r -> r.get("orderId").asLong()).collect(Collectors.toSet());
        assertThat(orderIds).hasSize(1);
        assertThat(responses.get(0).get("status").asText()).isEqualTo("FILLED");
        assertThat(responses.get(0).get("replayed").asBoolean()).isFalse();
        assertThat(responses.get(1).get("replayed").asBoolean()).isTrue();
        assertChargedOnce(fx, account);
    }

    @Test
    @DisplayName("IDEM-002: same key x 8 concurrent POST → all 201 (no 5xx), one orderId, held once, one journal")
    void idem002_concurrentReplayCreatesSingleOrder() throws Exception {
        JsonNode fx = RiskTestFixtures.load("order", "IDEM-002");
        TradingAccount account = openAccount(fx);
        String key = "idem2-" + account.getId();
        int threads = fx.get("threads").asInt();

        // When：8 條執行緒同一瞬間送同一個 key
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return place(account, fx, key);
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<JsonNode> bodies = new ArrayList<>();
            for (Future<MockHttpServletResponse> f : futures) {
                MockHttpServletResponse res = f.get(30, TimeUnit.SECONDS);
                // Then：沒有任何一條拿到 5xx（撞唯一索引不可外漏成 500）
                assertThat(res.getStatus())
                        .as("status of concurrent replay, body=%s", res.getContentAsString())
                        .isEqualTo(201);
                bodies.add(objectMapper.readTree(res.getContentAsString()));
            }

            Set<Long> orderIds = bodies.stream().map(b -> b.get("orderId").asLong()).collect(Collectors.toSet());
            assertThat(orderIds).hasSize(1);
            assertThat(bodies).allSatisfy(b -> assertThat(b.get("status").asText()).isEqualTo("FILLED"));
            assertThat(bodies.stream().filter(b -> !b.get("replayed").asBoolean()).count()).isEqualTo(1);
            assertChargedOnce(fx, account);
        } finally {
            pool.shutdownNow();
        }
    }

    private TradingAccount openAccount(JsonNode fx) {
        return accountBootstrapService.openWithFunds(
                fx.get("accountCodePrefix").asText() + UUID.randomUUID().toString().substring(0, 8),
                "IDEM fixture",
                RiskTestFixtures.decimal(fx, "initialFunds"));
    }

    private MockHttpServletResponse place(TradingAccount account, JsonNode fx, String key) throws Exception {
        String body = """
                {"tradingAccountId":%d,"symbol":"%s","side":"BUY","quantity":%s,"price":%s}
                """.formatted(account.getId(), fx.get("symbol").asText(),
                fx.get("quantity").asText(), fx.get("price").asText());
        return mockMvc.perform(post("/api/v1/orders")
                        .header("X-Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn()
                .getResponse();
    }

    /** 可用額度只少一筆名目金額；本帳戶只有一張單、一張成交分錄且借貸平衡。 */
    private void assertChargedOnce(JsonNode fx, TradingAccount account) {
        assertThat(atomicHoldService.getAvailable(account.getId()))
                .isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailable"));
        AccountBook book = AccountBook.of(account.getId(), orderRecordRepository, journalEntryRepository, ledgerLineRepository);
        assertThat(book.orders()).isEqualTo(fx.get("expectedOrders").asLong());
        assertThat(book.journals()).isEqualTo(fx.get("expectedJournals").asLong());
        BigDecimal notional = RiskTestFixtures.decimal(fx, "quantity").multiply(RiskTestFixtures.decimal(fx, "price"));
        assertThat(book.fillDebitSum()).isEqualByComparingTo(notional);
        assertThat(book.fillCreditSum()).isEqualByComparingTo(notional);
    }
}
