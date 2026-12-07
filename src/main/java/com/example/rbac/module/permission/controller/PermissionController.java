package com.example.rbac.module.permission.controller;

import com.example.rbac.common.api.ApiResponse;
import com.example.rbac.common.api.PageResponse;
import com.example.rbac.common.audit.AuditLog;
import com.example.rbac.common.security.RequirePermission;
import com.example.rbac.module.permission.dto.CreatePermissionRequest;
import com.example.rbac.module.permission.dto.UpdatePermissionRequest;
import com.example.rbac.module.permission.entity.Permission;
import com.example.rbac.module.permission.service.PermissionService;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;

@RestController
@RequestMapping("/api/permissions")
public class PermissionController {

    private final PermissionService permissionService;

    public PermissionController(PermissionService permissionService) {
        this.permissionService = permissionService;
    }

    @RequirePermission("permission:view")
    @GetMapping
    public ApiResponse<PageResponse<Permission>> getPermissions(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size,
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "code", required = false) String code,
            @RequestParam(name = "name", required = false) String name,
            @RequestParam(name = "status", required = false) Integer status) {
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), normalizeSize(size));
        return ApiResponse.success(PageResponse.of(
                permissionService.search(keyword, code, name, status, pageRequest)));
    }

    @RequirePermission("permission:view")
    @GetMapping("/{id}")
    public ApiResponse<Permission> getPermission(@PathVariable Integer id) {
        return ApiResponse.success(permissionService.getById(id));
    }

    @AuditLog(module = "权限管理", action = "创建权限")
    @RequirePermission("permission:create")
    @PostMapping
    public ApiResponse<Permission> createPermission(
            @Valid @RequestBody CreatePermissionRequest request) {
        return ApiResponse.success(permissionService.create(request));
    }

    @AuditLog(module = "权限管理", action = "更新权限")
    @RequirePermission("permission:update")
    @PutMapping("/{id}")
    public ApiResponse<Permission> updatePermission(
            @PathVariable Integer id,
            @Valid @RequestBody UpdatePermissionRequest request) {
        return ApiResponse.success(permissionService.update(id, request));
    }

    @AuditLog(module = "权限管理", action = "更新权限状态")
    @RequirePermission("permission:update")
    @PutMapping("/{id}/status")
    public ApiResponse<Permission> updatePermissionStatus(@PathVariable Integer id,
                                                          @RequestParam Integer status) {
        return ApiResponse.success(permissionService.updateStatus(id, status));
    }

    @AuditLog(module = "权限管理", action = "删除权限")
    @RequirePermission("permission:delete")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> deletePermission(@PathVariable Integer id) {
        permissionService.delete(id);
        return ApiResponse.success("权限已删除");
    }

    private int normalizeSize(int size) {
        if (size < 1) {
            return 10;
        }
        return Math.min(size, 100);
    }
}
