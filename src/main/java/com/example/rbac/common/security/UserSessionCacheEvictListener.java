package com.example.rbac.common.security;

import com.example.rbac.common.event.UserSecurityStateChangedEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Drops the cached account snapshot as soon as this instance revokes a token or
 * deletes an account, so the JWT filter rejects the next request immediately.
 */
@Component
public class UserSessionCacheEvictListener {

    private final UserSessionCache userSessionCache;

    public UserSessionCacheEvictListener(UserSessionCache userSessionCache) {
        this.userSessionCache = userSessionCache;
    }

    // After commit: a concurrent request must not repopulate the cache with the
    // pre-change version while the transaction is still open.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onUserSecurityStateChanged(UserSecurityStateChangedEvent event) {
        userSessionCache.evict(event.getUserId());
    }
}
