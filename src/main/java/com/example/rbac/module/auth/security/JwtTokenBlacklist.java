package com.example.rbac.module.auth.security;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Stateless JWT logout is implemented with an in-memory blacklist.
 * Entries expire together with the token lifetime. For a multi-instance
 * deployment, replace this with Redis; password changes are already revoked
 * globally through the token version stored on the user row.
 */
@Component
public class JwtTokenBlacklist {

    private final Cache<String, Boolean> blacklist;

    public JwtTokenBlacklist(@Value("${jwt.expiration:604800}") long expirationSeconds) {
        this.blacklist = CacheBuilder.newBuilder()
                .expireAfterWrite(expirationSeconds, TimeUnit.SECONDS)
                .maximumSize(100_000)
                .build();
    }

    public void invalidate(String token) {
        blacklist.put(token, true);
    }

    public boolean isInvalid(String token) {
        return blacklist.getIfPresent(token) != null;
    }
}
