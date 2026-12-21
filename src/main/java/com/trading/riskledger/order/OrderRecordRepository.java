package com.trading.riskledger.order;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 【職責】OrderRecord 持久化、冪等查詢、逾時 PENDING 掃描與列鎖。
 */
public interface OrderRecordRepository extends JpaRepository<OrderRecord, Long> {

    Optional<OrderRecord> findByIdempotencyKey(String idempotencyKey);

    long countByTradingAccountIdAndStatus(Long tradingAccountId, OrderStatus status);

    List<OrderRecord> findByTradingAccountIdOrderByIdDesc(Long tradingAccountId);

    /**
     * 以 {@code SELECT … FOR UPDATE} 取單並鎖列到交易結束。
     * <p>【概念】下單第二段（風控→預扣→過帳）、失敗補償、逾時回收三條路都先鎖同一列再看狀態，
     * 三者對同一張單互斥執行；誰先拿到鎖誰決定終態，後到者看到非 PENDING 就什麼都不做。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OrderRecord o where o.id = :id")
    Optional<OrderRecord> findByIdForUpdate(@Param("id") Long id);

    /**
     * 找出建立時間早於 {@code cutoff} 的指定狀態訂單（舊→新，筆數由 {@code page} 限制）。
     */
    List<OrderRecord> findByStatusAndCreatedAtBeforeOrderByIdAsc(OrderStatus status, Instant cutoff, Pageable page);
}
