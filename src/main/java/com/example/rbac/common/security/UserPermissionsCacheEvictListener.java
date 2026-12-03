package com.example.rbac.common.security;

import com.example.rbac.common.event.UserPermissionsChangedEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class UserPermissionsCacheEvictListener {

    private final UserPermissionCache userPermissionCache;

    public UserPermissionsCacheEvictListener(UserPermissionCache userPermissionCache) {
        this.userPermissionCache = userPermissionCache;
    }

    // Evict only after commit: a concurrent request must not repopulate the cache
    // with the pre-change permissions while the writer transaction is still open.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onUserPermissionsChanged(UserPermissionsChangedEvent event) {
        userPermissionCache.evict(event.getUserId());
    }
}
