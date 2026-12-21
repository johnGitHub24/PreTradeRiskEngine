package com.trading.riskledger.order;

import com.trading.riskledger.account.TradingAccount;
import com.trading.riskledger.account.TradingAccountRepository;
import com.trading.riskledger.config.OrderMetrics;
import com.trading.riskledger.config.RiskProperties;
import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.ledger.JournalEntryRepository;
import com.trading.riskledger.ledger.LedgerPostingService;
import com.trading.riskledger.matching.SimulatedMatchingEngine;
import com.trading.riskledger.order.dto.OrderRequest;
import com.trading.riskledger.order.dto.OrderResponse;
import com.trading.riskledger.risk.PreTradeRiskGuard;
import com.trading.riskledger.risk.RiskRejectLogRepository;
import com.trading.riskledger.risk.RiskRejectedException;
import com.trading.riskledger.support.RiskTestFixtures;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 【職責】{@link OrderService} 冪等分支的單元層（EOS {@code testing.md} §風險情境測試 · Idempotency）。
 * <p>【技巧】全部依賴用 Mockito 假物件；交易管理器也是假的（{@code TransactionTemplate} 只會呼叫
 * getTransaction／commit），重點驗「重送／撞索引時，風控鏈（含預扣）、撮合、過帳一次都沒被叫到」。
 * <p>【成對】IDEM-001／IDEM-002 ↔ {@code OrderIdempotencyIntegrationTest}（同 Case ID、同一份 fixture）。
 */
@DisplayName("OrderService idempotency (IDEM unit)")
class OrderServiceIdempotencyTest {

    private static final long ACCOUNT_ID = 42L;

    private TradingAccountRepository accounts;
    private OrderRecordRepository orders;
    private JournalEntryRepository journals;
    private PreTradeRiskGuard riskGuard;
    private SimulatedMatchingEngine matching;
    private LedgerPostingService ledger;
    private OrderService service;

    @BeforeEach
    void setUp() {
        accounts = mock(TradingAccountRepository.class);
        orders = mock(OrderRecordRepository.class);
        journals = mock(JournalEntryRepository.class);
        riskGuard = mock(PreTradeRiskGuard.class);
        matching = mock(SimulatedMatchingEngine.class);
        ledger = mock(LedgerPostingService.class);
        service = new OrderService(accounts, orders, mock(RiskRejectLogRepository.class), journals,
                riskGuard, matching, ledger, mock(OrderMetrics.class), new RiskProperties(),
                mock(AtomicHoldService.class), mock(PlatformTransactionManager.class), mock(EntityManager.class));
        when(accounts.findById(ACCOUNT_ID)).thenReturn(Optional.of(mock(TradingAccount.class)));
        when(journals.findFirstByOrderId(any())).thenReturn(Optional.empty());
    }

    @Test
    @DisplayName("IDEM-001: key already committed → returns stored order as replay, risk chain/hold/ledger untouched")
    void idem001_committedKeyShortCircuits() {
        JsonNode fx = RiskTestFixtures.load("order", "IDEM-001");
        OrderRecord stored = filledRecord(fx, "idem1-unit");
        when(orders.findByIdempotencyKey("idem1-unit")).thenReturn(Optional.of(stored));

        OrderResponse res = service.placeOrder(request(fx), "idem1-unit");

        assertThat(res.replayed()).isTrue();
        assertThat(res.status()).isEqualTo(OrderStatus.FILLED);
        verifyNoInteractions(riskGuard, matching, ledger);
        verify(orders, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("IDEM-001: replay of a rejected key → same 422 rule code, no new risk evaluation")
    void idem001_rejectedKeyReplaysSameRejection() {
        JsonNode fx = RiskTestFixtures.load("order", "IDEM-001");
        OrderRecord stored = OrderRecord.pending(ACCOUNT_ID, "idem1-rej", "FUND", OrderSide.BUY,
                BigDecimal.ONE, new BigDecimal("500.00"), new BigDecimal("500.0000"));
        stored.markRejected("R_INSUFFICIENT_FUNDS", "insufficient");
        when(orders.findByIdempotencyKey("idem1-rej")).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> service.placeOrder(request(fx), "idem1-rej"))
                .isInstanceOf(RiskRejectedException.class)
                .extracting(e -> ((RiskRejectedException) e).getRuleCode())
                .isEqualTo("R_INSUFFICIENT_FUNDS");
        verifyNoInteractions(riskGuard, matching, ledger);
    }

    @Test
    @DisplayName("IDEM-002: claiming the key hits unique index → no hold, returns the winner's committed order")
    void idem002_duplicateClaimNeverHolds() {
        JsonNode fx = RiskTestFixtures.load("order", "IDEM-002");
        OrderRecord winner = filledRecord(fx, "idem2-unit");
        // 第一次查：還沒提交（空）；撞索引後回查：第一筆已提交
        when(orders.findByIdempotencyKey("idem2-unit"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(orders.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_idempotency_key"));

        OrderResponse res = service.placeOrder(request(fx), "idem2-unit");

        assertThat(res.replayed()).isTrue();
        assertThat(res.status()).isEqualTo(OrderStatus.FILLED);
        verifyNoInteractions(riskGuard, matching, ledger);
    }

    @Test
    @DisplayName("IDEM: blank key is rejected before touching the database")
    void blankKeyRejectedUpFront() {
        JsonNode fx = RiskTestFixtures.load("order", "IDEM-001");

        assertThatThrownBy(() -> service.placeOrder(request(fx), " "))
                .isInstanceOf(RiskRejectedException.class);
        verify(orders, never()).findByIdempotencyKey(anyString());
        verifyNoInteractions(riskGuard);
    }

    private static OrderRequest request(JsonNode fx) {
        return new OrderRequest(ACCOUNT_ID, fx.get("symbol").asText(), OrderSide.BUY,
                RiskTestFixtures.decimal(fx, "quantity"), RiskTestFixtures.decimal(fx, "price"));
    }

    private static OrderRecord filledRecord(JsonNode fx, String key) {
        BigDecimal notional = RiskTestFixtures.decimal(fx, "quantity").multiply(RiskTestFixtures.decimal(fx, "price"));
        OrderRecord record = OrderRecord.pending(ACCOUNT_ID, key, fx.get("symbol").asText(), OrderSide.BUY,
                RiskTestFixtures.decimal(fx, "quantity"), RiskTestFixtures.decimal(fx, "price"), notional);
        record.markFilled(notional);
        return record;
    }
}
