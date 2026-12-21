package com.trading.riskledger.order;

import com.trading.riskledger.config.RiskProperties;
import com.trading.riskledger.hold.InMemoryAtomicHoldService;
import com.trading.riskledger.support.RiskTestFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 【職責】HOLD-005 單元層：{@link PendingOrderRecoveryService} 只回收「鎖到列時仍是逾時 PENDING」的單，
 * 退回預扣一次、標 {@code R_PENDING_TIMEOUT}；重跑不多退。
 * <p>【技巧】Repository 用 Mockito：掃描結果與「鎖列後讀到的那一列」分開給，
 * 模擬「掃描時是 PENDING、拿到鎖時正常流程已把它改成 FILLED」的競態；預扣用真的記憶體實作看額度。
 * <p>【概念】掃描結果只是候選名單，真正決定要不要回收的是鎖列之後重讀的狀態與建立時間。
 * <p>【成對】HOLD-005 ↔ {@code PendingOrderRecoveryIntegrationTest}（真 H2 列鎖＋併發清掃）。
 */
@DisplayName("Stale PENDING recovery (HOLD-005 unit)")
class PendingOrderRecoveryServiceTest {

    private static final long ACCOUNT_ID = 61L;

    @Test
    @DisplayName("HOLD-005: stale PENDING → hold released once, REJECTED/R_PENDING_TIMEOUT; raced-to-FILLED untouched; rerun no-op")
    void hold005_recoversStalePendingIdempotently() {
        JsonNode fx = RiskTestFixtures.load("order", "HOLD-005");
        BigDecimal amount = RiskTestFixtures.decimal(fx, "holdAmount");
        Instant staleAt = Instant.now().minusSeconds(fx.get("staleAgeSeconds").asLong());
        InMemoryAtomicHoldService hold = new InMemoryAtomicHoldService();
        hold.initAvailable(ACCOUNT_ID, RiskTestFixtures.decimal(fx, "initialFunds"));

        // Given：崩潰後留下的 PENDING（已預扣）
        OrderRecord stale = pending(fx, 1L, "h5-stale", staleAt);
        assertThat(hold.tryHold(ACCOUNT_ID, "h5-stale", amount)).isTrue();
        // Given：崩潰發生在預扣之前（沒有憑證）
        OrderRecord staleNoHold = pending(fx, 2L, "h5-nohold", staleAt);
        // Given：掃描時是 PENDING，拿到列鎖時正常流程已成交（預扣屬於這筆成交，不可退）
        OrderRecord racedSnapshot = pending(fx, 3L, "h5-raced", staleAt);
        OrderRecord racedLocked = pending(fx, 3L, "h5-raced", staleAt);
        racedLocked.markFilled(amount);
        assertThat(hold.tryHold(ACCOUNT_ID, "h5-raced", amount)).isTrue();
        assertThat(hold.getAvailable(ACCOUNT_ID))
                .isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailableBeforeRecovery"));

        OrderRecordRepository orders = mock(OrderRecordRepository.class);
        when(orders.findByStatusAndCreatedAtBeforeOrderByIdAsc(eq(OrderStatus.PENDING), any(), any()))
                .thenReturn(List.of(stale, staleNoHold, racedSnapshot));
        when(orders.findByIdForUpdate(1L)).thenReturn(Optional.of(stale));
        when(orders.findByIdForUpdate(2L)).thenReturn(Optional.of(staleNoHold));
        when(orders.findByIdForUpdate(3L)).thenReturn(Optional.of(racedLocked));
        RiskProperties props = new RiskProperties();
        PendingOrderRecoveryService recovery = new PendingOrderRecoveryService(
                orders, hold, props, mock(PlatformTransactionManager.class));

        // When：第一次清掃
        int first = recovery.recoverStalePending();

        // Then：兩筆逾時 PENDING 被收掉，只有有憑證的那筆退錢；已成交那筆不動
        assertThat(first).isEqualTo(fx.get("expectedRecovered").asInt());
        assertThat(stale.getStatus()).isEqualTo(OrderStatus.REJECTED);
        assertThat(stale.getRejectCode()).isEqualTo(fx.get("expectedRejectCode").asText());
        assertThat(staleNoHold.getStatus()).isEqualTo(OrderStatus.REJECTED);
        assertThat(racedLocked.getStatus()).isEqualTo(OrderStatus.FILLED);
        assertThat(hold.getAvailable(ACCOUNT_ID))
                .isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailableAfterRecovery"));

        // When／Then：再掃一次（掃描仍回同一批）→ 什麼都不做、不多退
        assertThat(recovery.recoverStalePending()).isZero();
        assertThat(hold.getAvailable(ACCOUNT_ID))
                .isEqualByComparingTo(RiskTestFixtures.decimal(fx, "expectedAvailableAfterRecovery"));

        // 掃描門檻＝現在 − pending-timeout（預設 2 分鐘）
        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(orders, times(2))
                .findByStatusAndCreatedAtBeforeOrderByIdAsc(eq(OrderStatus.PENDING), cutoff.capture(), any(Pageable.class));
        Duration timeout = props.getRecovery().getPendingTimeout();
        assertThat(cutoff.getValue()).isBetween(Instant.now().minus(timeout).minusSeconds(5), Instant.now().minus(timeout));
    }

    @Test
    @DisplayName("HOLD-005: PENDING younger than the timeout is never recovered even if listed")
    void hold005_freshPendingIsLeftAlone() {
        JsonNode fx = RiskTestFixtures.load("order", "HOLD-005");
        BigDecimal amount = RiskTestFixtures.decimal(fx, "holdAmount");
        InMemoryAtomicHoldService hold = new InMemoryAtomicHoldService();
        hold.initAvailable(ACCOUNT_ID, RiskTestFixtures.decimal(fx, "initialFunds"));
        OrderRecord fresh = pending(fx, 4L, "h5-fresh", Instant.now());
        assertThat(hold.tryHold(ACCOUNT_ID, "h5-fresh", amount)).isTrue();

        OrderRecordRepository orders = mock(OrderRecordRepository.class);
        when(orders.findByStatusAndCreatedAtBeforeOrderByIdAsc(eq(OrderStatus.PENDING), any(), any()))
                .thenReturn(List.of(fresh));
        when(orders.findByIdForUpdate(4L)).thenReturn(Optional.of(fresh));
        PendingOrderRecoveryService recovery = new PendingOrderRecoveryService(
                orders, hold, new RiskProperties(), mock(PlatformTransactionManager.class));

        assertThat(recovery.recoverStalePending()).isZero();
        assertThat(fresh.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(hold.getAvailable(ACCOUNT_ID))
                .isEqualByComparingTo(RiskTestFixtures.decimal(fx, "initialFunds").subtract(amount));
    }

    private static OrderRecord pending(JsonNode fx, long id, String key, Instant createdAt) {
        BigDecimal quantity = RiskTestFixtures.decimal(fx, "quantity");
        BigDecimal price = RiskTestFixtures.decimal(fx, "price");
        OrderRecord o = OrderRecord.pending(ACCOUNT_ID, key, fx.get("symbol").asText(), OrderSide.BUY,
                quantity, price, quantity.multiply(price));
        o.setId(id);
        o.setCreatedAt(createdAt);
        return o;
    }
}
