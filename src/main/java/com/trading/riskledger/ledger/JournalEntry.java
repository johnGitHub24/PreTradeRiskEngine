package com.trading.riskledger.ledger;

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
 * 【職責】日記帳憑證表頭（一筆成交對應一張 journal）。
 * 【技巧】class + Lombok {@code @Getter}/{@code @Setter}（非 record、勿 {@code @Data}）：
 * JPA 需要無參建構與可變欄位；{@code @Data} 的 equals／hashCode 不宜含全部欄位。
 * 【概念】Audit Trail 入口：由 order_id 可追溯整組借貸分錄。
 * Entity 有生命週期／dirty checking，必須可變；DTO／事件用 record。
 */
@Entity
@Table(name = "journal_entry")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JournalEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id")
    private Long orderId;

    @Column(nullable = false, length = 256)
    private String description;

    @Column(name = "posted_at", nullable = false)
    private Instant postedAt = Instant.now();

    public JournalEntry(Long orderId, String description) {
        this.orderId = orderId;
        this.description = description;
    }
}
