package com.trading.riskledger.order;

import com.trading.riskledger.account.TradingAccount;
import com.trading.riskledger.account.TradingAccountRepository;
import com.trading.riskledger.config.OrderMetrics;
import com.trading.riskledger.config.RiskProperties;
import com.trading.riskledger.hold.InMemoryAtomicHoldService;
import com.trading.riskledger.ledger.JournalEntryRepository;
import com.trading.riskledger.ledger.LedgerPostingService;
import com.trading.riskledger.matching.SimulatedMatchingEngine;
import com.trading.riskledger.order.dto.OrderRequest;
import com.trading.riskledger.risk.PreTradeRiskGuard;
import com.trading.riskledger.risk.RiskContext;
import com.trading.riskledger.risk.RiskRejectLogRepository;
import com.trading.riskledger.support.RiskTestFixtures;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 【職責】LEDGER-002 單元層：預扣成功後過帳失敗，{@link OrderService} 必須退回預扣並把訂單收成終態。
 * <p>【技巧】預扣用真的 {@link InMemoryAtomicHoldService}（看得到額度數字），其餘依賴用 Mockito；
 * 假風控鏈在 {@code evaluate} 時照正式 {@code AtomicHoldRule} 的方式「以冪等鍵為憑證」預扣，
 * 假過帳直接丟 {@link IllegalStateException} 模擬過帳寫到一半失敗。
 * <p>【概念】預扣在 DB 交易之外（記憶體／Redis），DB 回滾不會把錢還回去，只能靠補償主動退回。
 * <p>【成對】LEDGER-002 ↔ {@code LedgerCompensationIntegrationTest}（memory）／{@code RedisLedgerCompensationIntegrationTest}（redis）。
 */
@DisplayName("OrderService compensation on ledger failure (LEDGER-002 unit)")
class OrderServiceCompensationTest {

    private static final long ACCOUNT_ID = 52L;
    private static final long ORDER_ID = 7L;

    @Test
    @DisplayName("LEDGER-002: posting fails after hold → hold released, order REJECTED/R_INTERNAL_ERROR, not PENDING")
    void ledger002_postingFailureReleasesHold() {
        JsonNode fx = RiskTestFixtures.load("order", "LEDGER-002");
        String key = "led2-unit";
        BigDecimal quantity = RiskTestFixtures.decimal(fx, "quantity");
        BigDecimal price = RiskTestFixtures.decimal(fx, "price");
        BigDecimal notional = quantity.multiply(price).setScale(4, RoundingMode.HALF_UP);

        InMemoryAtomicHoldService hold = new InMemoryAtomicHoldService();
        hold.initAvailable(ACCOUNT_ID, RiskTestFixtures.decimal(fx, "initialFunds"));

        TradingAccountRepository accounts = mock(TradingAccountRepository.class);
        OrderRecordRepository orders = mock(OrderRecordRepository.class);
        PreTradeRiskGuard riskGuard = mock(PreTradeRiskGuard.class);
        LedgerPostingService ledger = mock(LedgerPostingService.class);
        when(accounts.findById(ACCOUNT_ID)).thenReturn(Optional.of(mock(TradingAccount.class)));
        when(orders.findByIdempotencyKey(key)).thenReturn(Optional.empty());

        // 佔位單：每次「從 DB 讀」都給一份新的 PENDING 副本，模擬第二個交易回滾後 DB 仍是已提交的 PENDING；
        // 第二個交易把它的副本改成 FILLED 後失敗 → 那份被丟棄，補償交易讀到的是另一份 PENDING
        AtomicReference<OrderRecord> lastRead = new AtomicReference<>();
        when(orders.saveAndFlush(any())).thenAnswer(inv -> committedPending(fx, key, notional));
        when(orders.findByIdForUpdate(ORDER_ID)).thenAnswer(inv -> {
            lastRead.set(committedPending(fx, key, notional));
            return Optional.of(lastRead.get());
        });

        doAnswer(inv -> {
            RiskContext ctx = inv.getArgument(0);
            assertThat(hold.tryHold(ctx.tradingAccountId(), ctx.idempotencyKey(), ctx.notional())).isTrue();
            return null;
        }).when(riskGuard).evaluate(any());
        when(ledger.postBuyFill(any(), any(), any(), any())).thenThrow(new IllegalStateException("ledger down midway"));

        OrderService service = new OrderService(accounts, orders, mock(RiskRejectLogRepository.class),
                mock(JournalEntryRepository.class), riskGuard, new SimulatedMatchingEngine(), ledger,
                mock(OrderMetrics.class), new RiskProperties(), hold,
                mock(PlatformTransactionManager.class), mock(EntityManager.class));

        // When：預扣成功 → 過帳失敗
        assertThatThrownBy(() -> service.placeOrder(
                new OrderRequest(ACCOUNT_ID, fx.get("symbol").asText(), OrderSide.BUY, quantity, price), key))
                .isInstanceOf(IllegalStateException.class);

        // Then：錢退回、訂單是終態
        assertThat(hold.getAvailable(ACCOUNT_ID)).isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailable"));
        OrderRecord compensated = lastRead.get();
        assertThat(compensated.getStatus()).isEqualTo(OrderStatus.valueOf(fx.get("expectedStatus").asText()));
        assertThat(compensated.getRejectCode()).isEqualTo(fx.get("expectedRejectCode").asText());
        // 補償重跑（例：之後逾時回收又掃到）也不會多退
        assertThat(hold.releaseHold(ACCOUNT_ID, key)).isFalse();
        assertThat(hold.getAvailable(ACCOUNT_ID)).isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailable"));
    }

    private static OrderRecord committedPending(JsonNode fx, String key, BigDecimal notional) {
        OrderRecord row = OrderRecord.pending(ACCOUNT_ID, key, fx.get("symbol").asText(), OrderSide.BUY,
                RiskTestFixtures.decimal(fx, "quantity"), RiskTestFixtures.decimal(fx, "price"), notional);
        row.setId(ORDER_ID);
        return row;
    }
}
