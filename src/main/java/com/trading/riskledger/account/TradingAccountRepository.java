package com.trading.riskledger.account;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 【職責】TradingAccount 持久化存取。
 */
public interface TradingAccountRepository extends JpaRepository<TradingAccount, Long> {

    Optional<TradingAccount> findByAccountCode(String accountCode);
}
