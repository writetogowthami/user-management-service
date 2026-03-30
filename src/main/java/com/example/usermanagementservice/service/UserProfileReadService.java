package com.example.usermanagementservice.service;

import com.example.usermanagementservice.config.CacheConfig;
import com.example.usermanagementservice.dto.user.UserResponse;
import com.example.usermanagementservice.exception.TransientDatabaseFailureDetector;
import com.example.usermanagementservice.mapper.UserMapper;
import com.example.usermanagementservice.model.User;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;

/**
 * Read-only profile access with optional short-TTL cache and stale-on-error degradation.
 * Never caches passwords or auth decisions.
 */
@Service
public class UserProfileReadService {

    private final UserService userService;
    private final UserMapper userMapper;
    private final Cache profileCache;
    private final boolean staleOnError;

    public UserProfileReadService(
            UserService userService,
            UserMapper userMapper,
            Optional<CacheManager> cacheManager,
            @Value("${app.cache.profile.stale-on-error:true}") boolean staleOnError
    ) {
        this.userService = userService;
        this.userMapper = userMapper;
        this.staleOnError = staleOnError;
        this.profileCache = cacheManager
                .map(cm -> cm.getCache(CacheConfig.USER_PROFILES_CACHE))
                .orElse(null);
    }

    public Optional<UserResponse> loadProfileForOwner(String email) {
        String cacheKey = normalizeEmail(email);
        try {
            Optional<User> user = userService.findByEmail(email);
            if (user.isEmpty()) {
                return Optional.empty();
            }
            UserResponse response = userMapper.toResponse(user.get());
            putCache(cacheKey, response);
            return Optional.of(response);
        } catch (CallNotPermittedException ex) {
            return staleOrPropagate(cacheKey, ex);
        } catch (DataAccessException ex) {
            if (TransientDatabaseFailureDetector.isTransientDatabaseFailure(ex)) {
                return staleOrPropagate(cacheKey, ex);
            }
            throw ex;
        }
    }

    private Optional<UserResponse> staleOrPropagate(String cacheKey, RuntimeException ex) {
        Optional<UserResponse> stale = readStale(cacheKey);
        if (stale.isPresent()) {
            return stale;
        }
        throw ex;
    }

    private Optional<UserResponse> readStale(String cacheKey) {
        if (!staleOnError || profileCache == null) {
            return Optional.empty();
        }
        Cache.ValueWrapper wrapper = profileCache.get(cacheKey);
        if (wrapper == null || wrapper.get() == null) {
            return Optional.empty();
        }
        if (wrapper.get() instanceof UserResponse response) {
            return Optional.of(response);
        }
        return Optional.empty();
    }

    private void putCache(String cacheKey, UserResponse response) {
        if (profileCache != null) {
            profileCache.put(cacheKey, response);
        }
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
