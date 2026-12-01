package com.trading.riskledger.config;

import com.trading.riskledger.account.AccountBootstrapService;
import com.trading.riskledger.account.TradingAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 【職責】種子資料：示範帳戶 DEMO-001、初始資金 10,000。
 * 【技巧】委派 AccountBootstrapService，與併發測試開戶路徑一致。
 * 【概念】後續買入：借可用資金、貸交割應付／持倉——與規格一致。
 */
@Component
public class DemoDataSeeder implements ApplicationRunner {

    public static final String DEMO_ACCOUNT_CODE = "DEMO-001";
    public static final BigDecimal INITIAL_FUNDS = new BigDecimal("10000.0000");

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final TradingAccountRepository tradingAccountRepository;
    private final AccountBootstrapService accountBootstrapService;

    public DemoDataSeeder(TradingAccountRepository tradingAccountRepository,
                          AccountBootstrapService accountBootstrapService) {
        this.tradingAccountRepository = tradingAccountRepository;
        this.accountBootstrapService = accountBootstrapService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (tradingAccountRepository.findByAccountCode(DEMO_ACCOUNT_CODE).isPresent()) {
            log.info("Demo account {} already present — skip seed", DEMO_ACCOUNT_CODE);
            return;
        }
        var account = accountBootstrapService.openWithFunds(DEMO_ACCOUNT_CODE, "Demo Trader", INITIAL_FUNDS);
        log.info("Seeded {} id={} funds={}", DEMO_ACCOUNT_CODE, account.getId(), INITIAL_FUNDS);
    }
}
