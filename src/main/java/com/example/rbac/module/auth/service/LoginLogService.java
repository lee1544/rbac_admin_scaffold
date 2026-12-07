package com.example.rbac.module.auth.service;

import com.example.rbac.module.auth.entity.LoginLog;
import com.example.rbac.module.auth.repository.LoginLogRepository;
import com.example.rbac.module.role.service.UserRoleService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class LoginLogService {

    private final LoginLogRepository loginLogRepository;
    private final UserRoleService userRoleService;

    public LoginLogService(LoginLogRepository loginLogRepository, UserRoleService userRoleService) {
        this.loginLogRepository = loginLogRepository;
        this.userRoleService = userRoleService;
    }

    /**
     * Login logs must survive the failure that caused them, so they are written
     * in an independent transaction.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String username,
                       Integer userId,
                       Integer orgId,
                       String ip,
                       String userAgent,
                       boolean success,
                       String failureReason) {
        LoginLog log = new LoginLog();
        log.setUsername(username);
        log.setUserId(userId);
        log.setOrgId(orgId);
        log.setIp(ip);
        log.setUserAgent(userAgent);
        log.setSuccess(success);
        log.setFailureReason(failureReason);
        log.setLoginTime(LocalDateTime.now());
        loginLogRepository.save(log);
    }

    /**
     * Super administrators may inspect every organization, other users only their own.
     */
    public Page<LoginLog> search(Integer currentUserId,
                                 Integer currentOrgId,
                                 Integer requestedOrgId,
                                 String username,
                                 Boolean success,
                                 Pageable pageable) {
        Integer scopeOrgId = userRoleService.isSuperAdmin(currentUserId)
                ? requestedOrgId
                : currentOrgId;
        return loginLogRepository.search(scopeOrgId, username, success, pageable);
    }
}
