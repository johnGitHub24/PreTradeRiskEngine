package com.trading.riskledger.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * 【職責】僅在 risk.hold.mode=redis 時啟用 Redis 連線與 {@code StringRedisTemplate}。
 * 【技巧】application.yml 預設排除 DataRedisAutoConfiguration，避免本機無 Redis 時 bootRun 失敗；
 * 這裡在 redis 模式才把它 {@link Import} 回來。{@code StringRedisTemplate} 直接用自動組態提供的那一個，
 * 不要再自己宣告同名 bean：Boot 4 預設禁止 bean 覆寫，重複宣告會讓 redis 模式整個起不來（CONC-002 抓到）。
 * 【概念】熱路徑預扣依賴 Redis；測試／Pure check 預設走 memory 實作，Redis 路徑由內嵌 redis-server 測。
 */
@Configuration
@ConditionalOnProperty(prefix = "risk.hold", name = "mode", havingValue = "redis")
@Import(DataRedisAutoConfiguration.class)
public class RedisHoldConfig {
}
