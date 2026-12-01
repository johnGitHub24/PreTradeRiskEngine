package com.trading.riskledger.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 【職責】啟用 @ConfigurationProperties 綁定。
 */
@Configuration
@EnableConfigurationProperties(RiskProperties.class)
public class AppConfig {
}
