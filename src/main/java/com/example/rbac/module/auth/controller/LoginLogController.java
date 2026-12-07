package com.example.rbac.module.auth.controller;

import com.example.rbac.common.api.ApiResponse;
import com.example.rbac.common.api.PageResponse;
import com.example.rbac.common.security.RequirePermission;
import com.example.rbac.common.security.UserContext;
import com.example.rbac.module.auth.entity.LoginLog;
import com.example.rbac.module.auth.service.LoginLogService;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/login-logs")
public class LoginLogController {

    private final LoginLogService loginLogService;

    public LoginLogController(LoginLogService loginLogService) {
        this.loginLogService = loginLogService;
    }

    @RequirePermission("login-log:view")
    @GetMapping
    public ApiResponse<PageResponse<LoginLog>> getLoginLogs(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size,
            @RequestParam(name = "username", required = false) String username,
            @RequestParam(name = "success", required = false) Boolean success,
            @RequestParam(name = "orgId", required = false) Integer orgId) {
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), normalizeSize(size));
        return ApiResponse.success(PageResponse.of(loginLogService.search(
                UserContext.getCurrentUserId(),
                UserContext.getCurrentOrgId(),
                orgId,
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
