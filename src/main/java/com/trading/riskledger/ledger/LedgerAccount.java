package com.trading.riskledger.ledger;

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

import java.time.Instant;

/**
 * 【職責】總帳科目（用戶可用資金、交割應付／持倉等）。
 * 【技巧】Lombok {@code @Getter}/{@code @Setter}（對齊 FinTechDemo；勿 record／{@code @Data}）。
 * 【概念】雙式記帳以科目為借貸雙方；餘額由 ledger_line 彙總。
 */
@Entity
@Table(name = "ledger_account")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LedgerAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String code;

    @Column(nullable = false, length = 128)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, length = 32)
    private LedgerAccountType accountType;

    @Column(name = "owner_account_id")
    private Long ownerAccountId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public LedgerAccount(String code, String name, LedgerAccountType accountType, Long ownerAccountId) {
        this.code = code;
        this.name = name;
        this.accountType = accountType;
        this.ownerAccountId = ownerAccountId;
    }
}
