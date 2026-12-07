package com.example.rbac.module.audit.service;

import com.example.rbac.module.audit.entity.AuditLogRecord;
import com.example.rbac.module.audit.repository.AuditLogRepository;
import com.example.rbac.module.role.service.UserRoleService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;
    private final UserRoleService userRoleService;

    public AuditLogService(AuditLogRepository auditLogRepository, UserRoleService userRoleService) {
        this.auditLogRepository = auditLogRepository;
        this.userRoleService = userRoleService;
    }

    /**
     * Written in a new transaction so a failed business operation still leaves an
     * audit trail after its transaction has been rolled back.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuditLogRecord record) {
        auditLogRepository.save(record);
    }

    /**
     * Super administrators may inspect every organization, other users only their own.
     */
    public Page<AuditLogRecord> search(Integer currentUserId,
                                       Integer currentOrgId,
                                       Integer requestedOrgId,
                                       String module,
                                       String action,
                                       String username,
                                       Boolean success,
                                       Pageable pageable) {
        Integer scopeOrgId = userRoleService.isSuperAdmin(currentUserId)
                ? requestedOrgId
                : currentOrgId;
        return auditLogRepository.search(scopeOrgId, module, action, username, success, pageable);
    }
}
