package com.example.rbac.module.auth.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the two-dimension lockout keys: account (username + IP) and IP.
 */
class LoginAttemptServiceTest {

    private final LoginAttemptService service = new LoginAttemptService(3, 6, 300);

    @Test
    void accountLocksAfterMaxFailuresFromSameIp() {
        assertFalse(service.onFailure("alice", "1.1.1.1"));
        assertFalse(service.onFailure("alice", "1.1.1.1"));
        assertTrue(service.onFailure("alice", "1.1.1.1"));
        assertTrue(service.isLocked("alice", "1.1.1.1"));
    }

    @Test
    void lockDoesNotSpreadAcrossIps() {
        // An attacker failing from their own address must not lock the victim out.
        for (int i = 0; i < 3; i++) {
            service.onFailure("alice", "9.9.9.9");
        }
        assertTrue(service.isLocked("alice", "9.9.9.9"));
        assertFalse(service.isLocked("alice", "8.8.8.8"));
    }

    @Test
    void ipLockTripsWhenUsernamesAreSprayedFromOneAddress() {
        // Six distinct usernames, one failure each: no account key reaches 3,
        // but the IP key reaches the ip threshold of 6.
        String[] usernames = {"u1", "u2", "u3", "u4", "u5", "u6"};
        for (int i = 0; i < usernames.length - 1; i++) {
            assertFalse(service.onFailure(usernames[i], "7.7.7.7"));
        }
        // The last failure trips the IP-wide threshold.
        assertTrue(service.onFailure(usernames[usernames.length - 1], "7.7.7.7"));
        assertTrue(service.isLocked("u1", "7.7.7.7"));
        assertTrue(service.isLocked("any-other-username", "7.7.7.7"));
        assertFalse(service.isLocked("any-other-username", "6.6.6.6"));
    }

    @Test
    void successResetsTheAccountCounter() {
        service.onFailure("bob", "3.3.3.3");
        service.onFailure("bob", "3.3.3.3");
        service.onSuccess("bob", "3.3.3.3");
        assertFalse(service.isLocked("bob", "3.3.3.3"));
        // Counter restarted: one more failure must not lock.
        assertFalse(service.onFailure("bob", "3.3.3.3"));
    }

    @Test
    void nullIpIsTolerated() {
        assertFalse(service.onFailure("carol", null));
        assertFalse(service.onFailure("carol", null));
        assertTrue(service.onFailure("carol", null));
        assertTrue(service.isLocked("carol", null));
        assertTrue(service.lockedMessage("carol", null).contains("锁定"));
    }
}