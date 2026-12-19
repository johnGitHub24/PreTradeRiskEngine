package com.trading.riskledger.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.context.annotation.Bean;

/**
 * 【職責】僅在 risk.hold.mode=redis 時啟用 Redis 與 StringRedisTemplate。
 * 【技巧】預設排除 DataRedisAutoConfiguration，避免本機無 Redis 時 bootRun 失敗。
 * 【概念】熱路徑預扣依賴 Redis；測試／Pure check 走 memory 實作。
 */
@Configuration
@ConditionalOnProperty(prefix = "risk.hold", name = "mode", havingValue = "redis")
@Import(DataRedisAutoConfiguration.class)
public class RedisHoldConfig {

    @Bean
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }
}
