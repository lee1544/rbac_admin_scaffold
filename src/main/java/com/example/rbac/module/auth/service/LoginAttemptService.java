package com.example.rbac.module.auth.service;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * In-memory failed-login counter. A username is locked for a short period after
 * too many consecutive failures. Replace with Redis when running multiple
 * instances, otherwise each instance keeps its own counter.
 */
@Component
public class LoginAttemptService {

    private final int maxFailures;
    private final int lockSeconds;
    private final Cache<String, Integer> failures;
    private final Cache<String, Boolean> locks;

    public LoginAttemptService(@Value("${security.login.max-failures:5}") int maxFailures,
                               @Value("${security.login.lock-seconds:300}") int lockSeconds) {
        this.maxFailures = Math.max(1, maxFailures);
        this.lockSeconds = Math.max(1, lockSeconds);
        this.failures = CacheBuilder.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(Math.max(this.lockSeconds, 900), TimeUnit.SECONDS)
                .build();
        this.locks = CacheBuilder.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(this.lockSeconds, TimeUnit.SECONDS)
                .build();
    }

    public boolean isLocked(String username) {
        return locks.getIfPresent(normalize(username)) != null;
    }

    /**
     * Returns true when this failure triggered a lockout.
     */
    public boolean onFailure(String username) {
        String key = normalize(username);
        Integer count = failures.asMap().merge(key, 1, Integer::sum);
        if (count != null && count >= maxFailures) {
            failures.invalidate(key);
            locks.put(key, Boolean.TRUE);
            return true;
        }
        return false;
    }

    public void onSuccess(String username) {
        String key = normalize(username);
        failures.invalidate(key);
        locks.invalidate(key);
    }

    public String lockedMessage() {
        long minutes = Math.max(1, (lockSeconds + 59) / 60);
        return "登录失败次数过多，账号已临时锁定，请 " + minutes + " 分钟后再试";
    }

    private String normalize(String username) {
        return username == null ? "" : username.trim();
    }
}
