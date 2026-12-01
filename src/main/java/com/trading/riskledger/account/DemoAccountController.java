package com.trading.riskledger.account;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/**
 * 【職責】Demo 開戶（對齊 FinTechDemo／Payment 的 reset／種子便利 API）。
 * 【技巧】併發展示用：每次開新帳戶注入 10000，避免污染 DEMO-001。
 */
@RestController
@RequestMapping("/api/v1/demo")
public class DemoAccountController {

    private final AccountBootstrapService accountBootstrapService;

    public DemoAccountController(AccountBootstrapService accountBootstrapService) {
        this.accountBootstrapService = accountBootstrapService;
    }

    /**
     * 開立示範帳戶並注入資金（預設 10000）。
     */
    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> open(@RequestParam(defaultValue = "10000") BigDecimal funds) {
        String code = "DEMO-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        TradingAccount account = accountBootstrapService.openWithFunds(code, "UI Demo", funds);
        return Map.of(
                "tradingAccountId", account.getId(),
                "accountCode", account.getAccountCode(),
                "funds", funds);
    }
}
