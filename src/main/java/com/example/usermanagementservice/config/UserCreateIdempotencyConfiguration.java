package com.example.usermanagementservice.config;

import com.example.usermanagementservice.idempotency.CaffeineUserCreateIdempotencyStore;
import com.example.usermanagementservice.idempotency.RedisUserCreateIdempotencyStore;
import com.example.usermanagementservice.idempotency.UserCreateIdempotencyStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration
public class UserCreateIdempotencyConfiguration {

    @Bean
    @ConditionalOnBean(StringRedisTemplate.class)
    UserCreateIdempotencyStore redisUserCreateIdempotencyStore(
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper
    ) {
        return new RedisUserCreateIdempotencyStore(stringRedisTemplate, objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean(UserCreateIdempotencyStore.class)
    UserCreateIdempotencyStore caffeineUserCreateIdempotencyStore(
            @Value("${app.idempotency.create-user.max-entries:50000}") long maxEntries,
            @Value("${app.idempotency.create-user.ttl-seconds:86400}") long ttlSeconds
    ) {
        return new CaffeineUserCreateIdempotencyStore(maxEntries, ttlSeconds);
    }
}
