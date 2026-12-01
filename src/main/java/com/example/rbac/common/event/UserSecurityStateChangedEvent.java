package com.example.rbac.common.event;

/**
 * Published when an account's session state changes: the token version is bumped
 * (password change, reset, enable/disable) or the account itself is deleted.
 * Listeners evict short-lived caches holding the account snapshot.
 */
public class UserSecurityStateChangedEvent {

    private final Integer userId;

    public UserSecurityStateChangedEvent(Integer userId) {
        this.userId = userId;
    }

    public Integer getUserId() {
        return userId;
    }
}
