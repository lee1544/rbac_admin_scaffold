package com.example.rbac.module.auth.service;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * In-memory failed-login counter with two key dimensions:
 * <ul>
 *   <li>Account key (username + client IP): limits credential stuffing against one
 *       account, while ensuring an attacker cannot lock out a victim's account by
 *       failing logins from their own address.</li>
 *   <li>IP key: a coarser net that stops username spraying (many usernames tried
 *       from one address), which would otherwise bypass the per-account lock.</li>
 * </ul>
 * Replace with Redis when running multiple instances, otherwise each instance keeps
 * its own counters. Note the IP is resolved from proxy headers by RequestUtils;
 * make sure the reverse proxy overwrites X-Forwarded-For/X-Real-IP, otherwise
 * clients can spoof it.
 */
@Component
public class LoginAttemptService {

    private static final String IP_KEY_PREFIX = "ip:";

    private final int maxFailures;
    private final int ipMaxFailures;
    private final int lockSeconds;
    private final Cache<String, Integer> failures;
    private final Cache<String, Boolean> locks;

    public LoginAttemptService(@Value("${security.login.max-failures:5}") int maxFailures,
                               @Value("${security.login.ip-max-failures:15}") int ipMaxFailures,
                               @Value("${security.login.lock-seconds:300}") int lockSeconds) {
        this.maxFailures = Math.max(1, maxFailures);
        // The IP-level threshold must never be lower than the per-account one,
        // otherwise a single account could lock the whole address earlier than
        // its own counter would.
        this.ipMaxFailures = Math.max(this.maxFailures, ipMaxFailures);
        this.lockSeconds = Math.max(1, lockSeconds);
        // Key cardinality is username x IP now, so the cap is larger than for a
        // plain username-only counter.
        this.failures = CacheBuilder.newBuilder()
                .maximumSize(50_000)
                .expireAfterWrite(Math.max(this.lockSeconds, 900), TimeUnit.SECONDS)
                .build();
        this.locks = CacheBuilder.newBuilder()
                .maximumSize(50_000)
                .expireAfterWrite(this.lockSeconds, TimeUnit.SECONDS)
                .build();
    }

    /**
     * True when either the account key (username + IP) or the IP key is locked.
     */
    public boolean isLocked(String username, String ip) {
        return locks.getIfPresent(accountKey(username, ip)) != null
                || (hasText(ip) && locks.getIfPresent(ipKey(ip)) != null);
    }

    /**
     * Records one failed attempt. Returns true when this failure triggered a
     * lockout (either the account key or the IP key reached its threshold).
     */
    public boolean onFailure(String username, String ip) {
        boolean locked = lockIfThresholdReached(accountKey(username, ip), maxFailures);
        if (hasText(ip)) {
            locked |= lockIfThresholdReached(ipKey(ip), ipMaxFailures);
        }
        return locked;
    }

    /**
     * Clears the per-account failure counter after a successful login. The IP-level
     * counter is intentionally left to expire on its own: one valid account must not
     * be able to reset the spray protection for its whole address.
     */
    public void onSuccess(String username, String ip) {
        String key = accountKey(username, ip);
        failures.invalidate(key);
        locks.invalidate(key);
    }

    public String lockedMessage(String username, String ip) {
        long minutes = Math.max(1, (lockSeconds + 59) / 60);
        if (hasText(ip) && locks.getIfPresent(ipKey(ip)) != null) {
            return "登录失败次数过多，当前网络环境已被临时锁定，请 " + minutes + " 分钟后再试";
        }
        return "登录失败次数过多，账号已临时锁定，请 " + minutes + " 分钟后再试";
    }

    private boolean lockIfThresholdReached(String key, int threshold) {
        Integer count = failures.asMap().merge(key, 1, Integer::sum);
        if (count != null && count >= threshold) {
            failures.invalidate(key);
            locks.put(key, Boolean.TRUE);
            return true;
        }
        return false;
    }

    private String accountKey(String username, String ip) {
        return normalize(username) + "|" + normalize(ip);
    }

    private String ipKey(String ip) {
        return IP_KEY_PREFIX + normalize(ip);
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}