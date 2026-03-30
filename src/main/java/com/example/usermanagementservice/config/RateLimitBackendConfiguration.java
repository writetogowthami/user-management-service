package com.example.usermanagementservice.config;

import com.example.usermanagementservice.security.InMemoryRateLimitBackend;
import com.example.usermanagementservice.security.RateLimitBackend;
import com.example.usermanagementservice.security.RedisRateLimitBackend;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration
public class RateLimitBackendConfiguration {

    @Bean
    @ConditionalOnProperty(name = "app.rate-limit.backend", havingValue = "redis")
    public RateLimitBackend redisRateLimitBackend(
            StringRedisTemplate stringRedisTemplate,
            @Value("${app.rate-limit.capacity:100}") long capacity,
            @Value("${app.rate-limit.refill-minutes:1}") long windowMinutes
    ) {
        return new RedisRateLimitBackend(stringRedisTemplate, capacity, windowMinutes);
    }

    @Bean
    @ConditionalOnProperty(name = "app.rate-limit.backend", havingValue = "memory", matchIfMissing = true)
    public RateLimitBackend inMemoryRateLimitBackend(
            @Value("${app.rate-limit.capacity:100}") long capacity,
            @Value("${app.rate-limit.refill-tokens:100}") long refillTokens,
            @Value("${app.rate-limit.refill-minutes:1}") long refillMinutes,
            @Value("${app.rate-limit.eviction-check-interval-ms:5000}") long evictionCheckIntervalMs,
            @Value("${app.rate-limit.max-clients:10000}") int maxClients
    ) {
        return new InMemoryRateLimitBackend(capacity, refillTokens, refillMinutes, evictionCheckIntervalMs, maxClients);
    }
}
