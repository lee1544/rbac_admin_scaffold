package com.example.rbac.common.security;

/**
 * Immutable snapshot of the account data the JWT filter needs on every request.
 * Cached for a few seconds so bursts of API calls do not re-read the user and
 * organization rows each time.
 */
public class AuthenticatedUser {

    private final Integer userId;
    private final String username;
    private final Integer orgId;
    private final int tokenVersion;
    private final boolean active;

    public AuthenticatedUser(Integer userId,
                             String username,
                             Integer orgId,
                             int tokenVersion,
                             boolean active) {
        this.userId = userId;
        this.username = username;
        this.orgId = orgId;
        this.tokenVersion = tokenVersion;
        this.active = active;
    }

    public Integer getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public Integer getOrgId() {
        return orgId;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    /**
     * True when both the account and its organization are enabled.
     */
    public boolean isActive() {
        return active;
    }
}
