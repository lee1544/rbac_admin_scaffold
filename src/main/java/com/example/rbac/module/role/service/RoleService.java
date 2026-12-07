package com.example.rbac.module.role.service;

import com.example.rbac.common.constant.SystemConstants;
import com.example.rbac.common.event.RolePermissionsChangedEvent;
import com.example.rbac.common.exception.BusinessException;
import com.example.rbac.common.exception.ForbiddenException;
import com.example.rbac.common.exception.NotFoundException;
import com.example.rbac.module.permission.entity.Permission;
import com.example.rbac.module.permission.service.PermissionService;
import com.example.rbac.module.role.dto.CreateRoleRequest;
import com.example.rbac.module.role.dto.UpdateRoleRequest;
import com.example.rbac.module.role.entity.Role;
import com.example.rbac.module.role.repository.RoleRepository;
import com.example.rbac.module.role.repository.UserRoleRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class RoleService {

    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final PermissionService permissionService;
    private final UserRoleService userRoleService;
    private final ApplicationEventPublisher eventPublisher;

    public RoleService(RoleRepository roleRepository,
                       UserRoleRepository userRoleRepository,
                       PermissionService permissionService,
                       UserRoleService userRoleService,
                       ApplicationEventPublisher eventPublisher) {
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.permissionService = permissionService;
        this.userRoleService = userRoleService;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Super administrators may inspect another organization's roles by passing orgId.
     */
    public Integer resolveTargetOrgId(Integer currentUserId, Integer currentOrgId, Integer requestedOrgId) {
        if (requestedOrgId == null || requestedOrgId.equals(currentOrgId)) {
            return currentOrgId;
        }
        if (!userRoleService.isSuperAdmin(currentUserId)) {
            throw new ForbiddenException("无权查看其他组织的角色");
        }
        return requestedOrgId;
    }

    public Page<Role> getRolesByOrgId(Integer orgId, String roleName, Pageable pageable) {
        Page<Role> page = roleRepository.searchByOrgId(orgId, roleName, pageable);
        List<Role> roles = page.getContent();
        if (roles.isEmpty()) {
            return page;
        }
        Map<Integer, List<Permission>> permissionsByRole = permissionService.getPermissionsByRoleIds(
                roles.stream().map(Role::getId).collect(Collectors.toList()));
        roles.forEach(role -> role.setPermissions(
                permissionsByRole.getOrDefault(role.getId(), Collections.emptyList())));
        return page;
    }

    public Role getRoleById(Integer id, Integer currentUserId, Integer currentOrgId) {
        Role role = findRole(id);
        checkRoleAccess(role, currentUserId, currentOrgId);
        role.setPermissions(permissionService.getPermissionsByRoleId(id));
        return role;
    }

    @Transactional
    public Role createRole(Integer orgId, CreateRoleRequest request) {
        String roleCode = request.getRoleCode().trim();
        checkRoleCodeNotReserved(roleCode);
        if (roleRepository.existsByRoleCodeAndOrgId(roleCode, orgId)) {
            throw new BusinessException("角色编码已存在");
        }
        Role role = new Role();
        role.setRoleCode(roleCode);
        role.setRoleName(request.getRoleName().trim());
        role.setDescription(request.getDescription());
        role.setOrgId(orgId);
        role.setStatus(request.getStatus() == null ? SystemConstants.STATUS_ENABLED : request.getStatus());
        return roleRepository.save(role);
    }

    /**
     * Creates an organization-scoped system role only when it does not exist yet.
     * Used by organization creation and data initialization.
     */
    @Transactional
    public Role ensureSystemRole(Integer orgId,
                                 String roleCode,
                                 String roleName,
                                 String description,
                                 String[] permissionCodes) {
        Optional<Role> existing = roleRepository.findByRoleCodeAndOrgId(roleCode, orgId);
        if (existing.isPresent()) {
            return existing.get();
        }
        Role role = new Role();
        role.setRoleCode(roleCode);
        role.setRoleName(roleName);
        role.setDescription(description);
        role.setOrgId(orgId);
        role.setStatus(SystemConstants.STATUS_ENABLED);
        roleRepository.save(role);
        permissionService.assignPermissionsByCodesToRole(role.getId(), permissionCodes);
        return role;
    }

    @Transactional
    public Role updateRole(Integer id,
                           UpdateRoleRequest request,
                           Integer currentUserId,
                           Integer currentOrgId) {
        Role role = findRole(id);
        checkRoleAccess(role, currentUserId, currentOrgId);
        Integer previousStatus = role.getStatus();
        if (SystemConstants.SUPER_ADMIN_ROLE_CODE.equals(role.getRoleCode())
                && Integer.valueOf(SystemConstants.STATUS_DISABLED).equals(request.getStatus())) {
            throw new BusinessException("超级管理员角色不能禁用");
        }
        role.setRoleName(request.getRoleName().trim());
        role.setDescription(request.getDescription());
        if (request.getStatus() != null) {
            role.setStatus(request.getStatus());
        }
        Role saved = roleRepository.save(role);
        if (!Objects.equals(previousStatus, saved.getStatus())) {
            // Disabling/enabling a role changes the effective permissions of every member.
            eventPublisher.publishEvent(new RolePermissionsChangedEvent(id));
        }
        return saved;
    }

    @Transactional
    public void deleteRole(Integer id, Integer currentUserId, Integer currentOrgId) {
        Role role = findRole(id);
        checkRoleAccess(role, currentUserId, currentOrgId);
        String roleCode = role.getRoleCode();
        if (SystemConstants.SUPER_ADMIN_ROLE_CODE.equals(roleCode)) {
            throw new BusinessException("超级管理员角色不能删除");
        }
        if (roleCode.startsWith(SystemConstants.ORG_ADMIN_ROLE_CODE_PREFIX)) {
            throw new BusinessException("组织管理员角色不能删除");
        }
        if (roleCode.startsWith(SystemConstants.ORG_USER_ROLE_CODE_PREFIX)) {
            throw new BusinessException("组织普通用户角色不能删除");
        }

        // clearRolePermissions publishes the cache eviction event before relations are removed.
        permissionService.clearRolePermissions(id);
        userRoleRepository.deleteByRoleId(id);
        roleRepository.delete(role);
    }

    @Transactional
    public void assignPermissionsToRole(Integer roleId,
                                        List<Integer> permissionIds,
                                        Integer currentUserId,
                                        Integer currentOrgId) {
        Role role = findRole(roleId);
        checkRoleAccess(role, currentUserId, currentOrgId);
        // Only permissions that are actually being added need the grant-scope check.
        Set<Integer> existingIds = permissionService.getPermissionsByRoleId(roleId).stream()
                .map(Permission::getId)
                .collect(Collectors.toSet());
        List<Integer> addedIds = permissionIds == null
                ? Collections.emptyList()
                : permissionIds.stream()
                        .filter(Objects::nonNull)
                        .distinct()
                        .filter(id -> !existingIds.contains(id))
                        .collect(Collectors.toList());
        checkPermissionGrantScope(addedIds, currentUserId);
        permissionService.assignPermissionsToRole(roleId, permissionIds);
    }

    /**
     * System role codes are provisioned by the application only. Allowing them through
     * the API would let an organization administrator forge e.g. a local SUPER_ADMIN role.
     */
    private void checkRoleCodeNotReserved(String roleCode) {
        if (SystemConstants.SUPER_ADMIN_ROLE_CODE.equals(roleCode)
                || roleCode.startsWith(SystemConstants.ORG_ADMIN_ROLE_CODE_PREFIX)
                || roleCode.startsWith(SystemConstants.ORG_USER_ROLE_CODE_PREFIX)) {
            throw new BusinessException("角色编码为系统保留，不能使用: " + roleCode);
        }
    }

    /**
     * Non-super administrators may only grant permissions they already hold.
     * This prevents an organization administrator from creating a privileged
     * role and assigning it to themselves.
     */
    private void checkPermissionGrantScope(List<Integer> permissionIds, Integer currentUserId) {
        if (userRoleService.isSuperAdmin(currentUserId)) {
            return;
        }
        Set<String> owned = new HashSet<>(permissionService.getPermissionCodesByRoleIds(
                userRoleService.getRoleIdsByUserId(currentUserId)));
        List<String> unauthorized = permissionService.getPermissionsByIds(permissionIds).stream()
                .map(Permission::getPermissionCode)
                .filter(code -> !owned.contains(code))
                .distinct()
                .collect(Collectors.toList());
        if (!unauthorized.isEmpty()) {
            throw new ForbiddenException("无权授予未持有的权限: " + String.join(", ", unauthorized));
        }
    }

    public List<Permission> getRolePermissions(Integer roleId,
                                               Integer currentUserId,
                                               Integer currentOrgId) {
        Role role = findRole(roleId);
        checkRoleAccess(role, currentUserId, currentOrgId);
        return permissionService.getPermissionsByRoleId(roleId);
    }

    private void checkRoleAccess(Role role, Integer currentUserId, Integer currentOrgId) {
        if (userRoleService.isSuperAdmin(currentUserId)) {
            return;
        }
        if (role.getOrgId() == null || !Objects.equals(role.getOrgId(), currentOrgId)) {
            throw new ForbiddenException("无权操作该角色");
        }
        if (SystemConstants.SUPER_ADMIN_ROLE_CODE.equals(role.getRoleCode())) {
            throw new ForbiddenException("无权操作超级管理员角色");
        }
    }

    private Role findRole(Integer id) {
        return roleRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("角色不存在"));
    }
}
