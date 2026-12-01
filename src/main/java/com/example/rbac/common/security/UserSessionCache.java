package com.example.rbac.common.security;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Short-lived cache of the account snapshot used by the JWT filter: userId ->
 * username/orgId/tokenVersion/active. Entries are evicted immediately on the
 * instance handling a password, status or account change; other instances see the
 * change within the configured TTL (default 30s).
 *
 * Keep the TTL small: it bounds how long a disabled account or a revoked token
 * version can still pass authentication on another instance.
 */
@Component
public class UserSessionCache {

    private final Cache<Integer, Optional<AuthenticatedUser>> cache;
    private final boolean enabled;

    public UserSessionCache(@Value("${security.session-cache-seconds:30}") long ttlSeconds) {
        // 0 (or a negative value) disables the cache: every request reads the database.
        this.enabled = ttlSeconds > 0;
        this.cache = CacheBuilder.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(Math.max(1, ttlSeconds), TimeUnit.SECONDS)
                .build();
    }

    /**
     * Returns null on a cache miss and Optional.empty() when the user is known to
     * be missing, so deleted accounts do not hit the database on every request.
     */
    public Optional<AuthenticatedUser> get(Integer userId) {
        return enabled ? cache.getIfPresent(userId) : null;
    }

    public void put(Integer userId, Optional<AuthenticatedUser> snapshot) {
        if (enabled) {
            cache.put(userId, snapshot);
        }
    }

    public void evict(Integer userId) {
        if (userId != null) {
            cache.invalidate(userId);
        }
    }

    public void evictAll() {
        cache.invalidateAll();
    }
}
