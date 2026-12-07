package com.example.rbac.module.audit.controller;

import com.example.rbac.common.api.ApiResponse;
import com.example.rbac.common.api.PageResponse;
import com.example.rbac.common.security.RequirePermission;
import com.example.rbac.common.security.UserContext;
import com.example.rbac.module.audit.entity.AuditLogRecord;
import com.example.rbac.module.audit.service.AuditLogService;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit-logs")
public class AuditLogController {

    private final AuditLogService auditLogService;

    public AuditLogController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @RequirePermission("audit-log:view")
    @GetMapping
    public ApiResponse<PageResponse<AuditLogRecord>> getAuditLogs(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size,
            @RequestParam(name = "module", required = false) String module,
            @RequestParam(name = "action", required = false) String action,
            @RequestParam(name = "username", required = false) String username,
            @RequestParam(name = "success", required = false) Boolean success,
            @RequestParam(name = "orgId", required = false) Integer orgId) {
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), normalizeSize(size));
        return ApiResponse.success(PageResponse.of(auditLogService.search(
                UserContext.getCurrentUserId(),
                UserContext.getCurrentOrgId(),
                orgId,
                module,
                action,
                username,
                success,
                pageRequest)));
    }

    private int normalizeSize(int size) {
        if (size < 1) {
            return 10;
        }
        return Math.min(size, 100);
    }
}
