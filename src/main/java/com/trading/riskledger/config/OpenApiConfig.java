package com.trading.riskledger.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 【職責】OpenAPI／Swagger 設定（對齊 FinTechDemo「可點可試」體驗）。
 * 【概念】本倉無 JWT；文件聚焦風控下單與帳戶快照。
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI riskLedgerOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("PreTradeRiskEngine — fintech-core-risk-ledger API")
                        .description("交易前風控 + Atomic Hold + 雙式記帳。Header 必帶 X-Idempotency-Key。")
                        .version("0.1.0"));
    }
}
