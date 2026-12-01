package com.trading.riskledger.risk;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * 【職責】風控拒絕稽核日誌。
 * 【技巧】Lombok {@code @Getter}/{@code @Setter}（對齊 FinTechDemo Entity 寫法）。
 */
@Entity
@Table(name = "risk_reject_log")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RiskRejectLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "idempotency_key", length = 128)
    private String idempotencyKey;

    @Column(name = "trading_account_id")
    private Long tradingAccountId;

    @Column(name = "rule_code", nullable = false, length = 64)
    private String ruleCode;

    @Column(nullable = false, length = 512)
    private String reason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public RiskRejectLog(String idempotencyKey, Long tradingAccountId, String ruleCode, String reason) {
        this.idempotencyKey = idempotencyKey;
        this.tradingAccountId = tradingAccountId;
        this.ruleCode = ruleCode;
        this.reason = reason;
    }
}
