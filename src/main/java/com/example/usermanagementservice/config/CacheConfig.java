package com.example.usermanagementservice.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
@EnableCaching
@ConditionalOnProperty(name = "app.cache.profile.enabled", havingValue = "true")
public class CacheConfig {

    public static final String USER_PROFILES_CACHE = "userProfiles";

    @Bean
    public CacheManager userProfileCacheManager(
            @Value("${app.cache.profile.ttl-seconds:60}") int ttlSeconds,
            @Value("${app.cache.profile.max-entries:10000}") long maxEntries
    ) {
        CaffeineCacheManager manager = new CaffeineCacheManager(USER_PROFILES_CACHE);
        manager.setCaffeine(Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofSeconds(Math.max(1, ttlSeconds)))
                .maximumSize(Math.max(1, maxEntries)));
        return manager;
    }
}
