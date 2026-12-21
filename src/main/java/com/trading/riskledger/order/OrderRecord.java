package com.trading.riskledger.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 【職責】訂單落庫（含冪等鍵與風控拒絕碼）。
 * 【技巧】Lombok {@code @Getter}/{@code @Setter}（對齊 FinTechDemo OrderEntity；勿 {@code @Data}）。
 * 【概念】FILLED 必有對應 journal；REJECTED 另寫 risk_reject_log；PENDING＝佔冪等鍵中（短交易提交後，下一個交易改成終態）。
 * <p>索引 {@code idx_order_status_created} 供逾時回收以「status＝PENDING 且 created_at 早於門檻」掃描候選。
 */
@Entity
@Table(name = "order_record",
        indexes = @Index(name = "idx_order_status_created", columnList = "status, created_at"))
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trading_account_id", nullable = false)
    private Long tradingAccountId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    @Column(nullable = false, length = 32)
    private String symbol;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private OrderSide side;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal quantity;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal price;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal notional;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private OrderStatus status;

    @Column(name = "reject_code", length = 64)
    private String rejectCode;

    @Column(name = "reject_reason", length = 512)
    private String rejectReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /**
     * 佔位單：在跑風控鏈（含原子預扣）之前先寫入，靠 idempotency_key 唯一索引搶下這個冪等鍵。
     */
    public static OrderRecord pending(Long tradingAccountId, String idempotencyKey, String symbol,
                                      OrderSide side, BigDecimal quantity, BigDecimal price, BigDecimal notional) {
        OrderRecord o = base(tradingAccountId, idempotencyKey, symbol, side, quantity, price, notional);
        o.setStatus(OrderStatus.PENDING);
        return o;
    }

    /** 佔位單 → 成交（第二個交易內改寫）。 */
    public void markFilled(BigDecimal filledNotional) {
        this.status = OrderStatus.FILLED;
        this.notional = filledNotional;
    }

    /** 佔位單 → 風控拒絕、處理失敗（補償交易）或逾時回收（回收交易）。 */
    public void markRejected(String code, String reason) {
        this.status = OrderStatus.REJECTED;
        this.rejectCode = code;
        this.rejectReason = reason;
    }

    private static OrderRecord base(Long tradingAccountId, String idempotencyKey, String symbol,
                                    OrderSide side, BigDecimal quantity, BigDecimal price, BigDecimal notional) {
        OrderRecord o = new OrderRecord();
        o.setTradingAccountId(tradingAccountId);
        o.setIdempotencyKey(idempotencyKey);
        o.setSymbol(symbol);
        o.setSide(side);
        o.setQuantity(quantity);
        o.setPrice(price);
        o.setNotional(notional);
        return o;
    }
}
