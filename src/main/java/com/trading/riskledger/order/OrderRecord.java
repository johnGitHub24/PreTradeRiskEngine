package com.trading.riskledger.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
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
 * 【概念】FILLED 必有對應 journal；REJECTED 另寫 risk_reject_log。
 */
@Entity
@Table(name = "order_record")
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

    public static OrderRecord filled(Long tradingAccountId, String idempotencyKey, String symbol,
                                     OrderSide side, BigDecimal quantity, BigDecimal price, BigDecimal notional) {
        OrderRecord o = base(tradingAccountId, idempotencyKey, symbol, side, quantity, price, notional);
        o.setStatus(OrderStatus.FILLED);
        return o;
    }

    public static OrderRecord rejected(Long tradingAccountId, String idempotencyKey, String symbol,
                                       OrderSide side, BigDecimal quantity, BigDecimal price, BigDecimal notional,
                                       String rejectCode, String rejectReason) {
        OrderRecord o = base(tradingAccountId, idempotencyKey, symbol, side, quantity, price, notional);
        o.setStatus(OrderStatus.REJECTED);
        o.setRejectCode(rejectCode);
        o.setRejectReason(rejectReason);
        return o;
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
