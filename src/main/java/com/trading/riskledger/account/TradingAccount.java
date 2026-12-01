package com.trading.riskledger.account;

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
 * 【職責】交易帳戶主檔（下單與風控的帳本擁有者）。
 * 【技巧】Lombok {@code @Getter}/{@code @Setter}（對齊 FinTechDemo Entity；勿 {@code @Data}）。
 * 【概念】可用資金不存在此表列；熱路徑在 Hold 層，落地後由 ledger_line 推導。
 */
@Entity
@Table(name = "trading_account")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TradingAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_code", nullable = false, unique = true, length = 64)
    private String accountCode;

    @Column(name = "display_name", nullable = false, length = 128)
    private String displayName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public TradingAccount(String accountCode, String displayName) {
        this.accountCode = accountCode;
        this.displayName = displayName;
    }
}
