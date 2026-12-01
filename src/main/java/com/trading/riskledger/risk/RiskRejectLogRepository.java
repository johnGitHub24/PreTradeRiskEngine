package com.trading.riskledger.risk;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 【職責】RiskRejectLog 持久化。
 */
public interface RiskRejectLogRepository extends JpaRepository<RiskRejectLog, Long> {
}
