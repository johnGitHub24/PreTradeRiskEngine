package com.trading.riskledger.order;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 【職責】OrderRecord 持久化與冪等查詢。
 */
public interface OrderRecordRepository extends JpaRepository<OrderRecord, Long> {

    Optional<OrderRecord> findByIdempotencyKey(String idempotencyKey);

    long countByTradingAccountIdAndStatus(Long tradingAccountId, OrderStatus status);

    List<OrderRecord> findByTradingAccountIdOrderByIdDesc(Long tradingAccountId);
}
