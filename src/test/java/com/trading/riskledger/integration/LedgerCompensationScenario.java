package com.trading.riskledger.integration;

import com.trading.riskledger.account.AccountBootstrapService;
import com.trading.riskledger.account.TradingAccount;
import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.ledger.JournalEntryRepository;
import com.trading.riskledger.ledger.LedgerLineRepository;
import com.trading.riskledger.ledger.LedgerPostingService;
import com.trading.riskledger.order.OrderRecord;
import com.trading.riskledger.order.OrderRecordRepository;
import com.trading.riskledger.order.OrderService;
import com.trading.riskledger.order.OrderSide;
import com.trading.riskledger.order.OrderStatus;
import com.trading.riskledger.order.dto.OrderRequest;
import com.trading.riskledger.risk.RiskRejectedException;
import com.trading.riskledger.support.AccountBook;
import com.trading.riskledger.support.RiskTestFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 【職責】LEDGER-002 整合情境本體：真 Spring context、真 H2、真預扣實作，只把過帳換成會失敗的假物件。
 * <p>【技巧】抽象類別放共用的 Given／When／Then，memory 與 redis 兩個子類別各自決定 {@code risk.hold.mode}
 * （與內嵌 Redis 連線），同一份斷言跑兩種預扣實作；{@link MockitoBean} 取代 {@link LedgerPostingService}，
 * 過帳一被呼叫就丟例外，模擬「預扣已成功、分錄寫到一半失敗」。
 * <p>【概念】DB 交易回滾只會撤掉訂單／分錄的變更，記憶體或 Redis 裡被扣掉的額度不在交易內，
 * 不主動退回就會永遠少一筆；斷言看三處終態：可用額度、訂單狀態、本帳戶成交分錄張數。
 */
abstract class LedgerCompensationScenario {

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
    @MockitoBean
    private LedgerPostingService ledgerPostingService;

    /** 子類別確認實際載入的是哪一種預扣實作。 */
    protected abstract Class<? extends AtomicHoldService> expectedHoldImpl();

    @Test
    @DisplayName("LEDGER-002: hold succeeded, ledger posting fails → available restored, order REJECTED/R_INTERNAL_ERROR, no journal")
    void ledger002_postingFailureCompensatesHold() {
        JsonNode fx = RiskTestFixtures.load("order", "LEDGER-002");
        assertThat(atomicHoldService).isInstanceOf(expectedHoldImpl());
        when(ledgerPostingService.postBuyFill(any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("ledger down midway"));
        TradingAccount account = accountBootstrapService.openWithFunds(
                fx.get("accountCodePrefix").asText() + UUID.randomUUID().toString().substring(0, 8),
                "LEDGER-002",
                RiskTestFixtures.decimal(fx, "initialFunds"));
        String key = "led2-" + account.getId();
        OrderRequest req = new OrderRequest(account.getId(), fx.get("symbol").asText(), OrderSide.BUY,
                RiskTestFixtures.decimal(fx, "quantity"), RiskTestFixtures.decimal(fx, "price"));

        // When：風控（含預扣）通過 → 過帳失敗
        assertThatThrownBy(() -> orderService.placeOrder(req, key)).isInstanceOf(IllegalStateException.class);

        // Then：額度退回、訂單終態、無成交分錄
        assertThat(atomicHoldService.getAvailable(account.getId()))
                .isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailable"));
        OrderRecord order = orderRecordRepository.findByIdempotencyKey(key).orElseThrow();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.valueOf(fx.get("expectedStatus").asText()));
        assertThat(order.getRejectCode()).isEqualTo(fx.get("expectedRejectCode").asText());
        AccountBook book = AccountBook.of(account.getId(), orderRecordRepository, journalEntryRepository, ledgerLineRepository);
        assertThat(book.journals()).isEqualTo(fx.get("expectedJournals").asLong());

        // 同 key 重送：回同一個 422，不再預扣
        assertThatThrownBy(() -> orderService.placeOrder(req, key))
                .isInstanceOf(RiskRejectedException.class)
                .extracting(e -> ((RiskRejectedException) e).getRuleCode())
                .isEqualTo(fx.get("expectedRejectCode").asText());
        assertThat(atomicHoldService.getAvailable(account.getId()))
                .isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailable"));
    }
}
