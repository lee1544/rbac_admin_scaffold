package com.example.rbac.module.permission.service;

import com.example.rbac.common.constant.SystemConstants;
import com.example.rbac.common.event.RolePermissionsChangedEvent;
import com.example.rbac.common.exception.BusinessException;
import com.example.rbac.common.exception.NotFoundException;
import com.example.rbac.module.permission.dto.CreatePermissionRequest;
import com.example.rbac.module.permission.dto.UpdatePermissionRequest;
import com.example.rbac.module.permission.entity.Permission;
import com.example.rbac.module.permission.entity.RolePermission;
import com.example.rbac.module.permission.repository.PermissionRepository;
import com.example.rbac.module.permission.repository.RolePermissionRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class PermissionService {

    private final PermissionRepository permissionRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final ApplicationEventPublisher eventPublisher;

    public PermissionService(PermissionRepository permissionRepository,
                             RolePermissionRepository rolePermissionRepository,
                             ApplicationEventPublisher eventPublisher) {
        this.permissionRepository = permissionRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.eventPublisher = eventPublisher;
    }

    public Page<Permission> search(String keyword, String code, String name, Integer status, Pageable pageable) {
        return permissionRepository.search(keyword, code, name, status, pageable);
    }

    public Permission getById(Integer id) {
        return permissionRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("权限不存在"));
    }

    @Transactional
    public Permission create(CreatePermissionRequest request) {
        String code = request.getPermissionCode().trim();
        if (permissionRepository.existsByPermissionCode(code)) {
            throw new BusinessException("权限编码已存在");
        }
        Permission permission = new Permission();
        permission.setPermissionCode(code);
        permission.setPermissionName(request.getPermissionName().trim());
        permission.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        return permissionRepository.save(permission);
    }

    @Transactional
    public Permission update(Integer id, UpdatePermissionRequest request) {
        Permission permission = getById(id);
        boolean authChanged = false;
        if (request.getPermissionCode() != null) {
            String code = request.getPermissionCode().trim();
            if (!code.equals(permission.getPermissionCode())
                    && permissionRepository.existsByPermissionCode(code)) {
                throw new BusinessException("权限编码已存在");
            }
            if (!code.equals(permission.getPermissionCode())) {
                authChanged = true;
            }
            permission.setPermissionCode(code);
        }
        if (request.getPermissionName() != null) {
            permission.setPermissionName(request.getPermissionName().trim());
        }
        if (request.getStatus() != null) {
            if (!Objects.equals(permission.getStatus(), request.getStatus())) {
                authChanged = true;
            }
            permission.setStatus(request.getStatus());
        }
        Permission saved = permissionRepository.save(permission);
        if (authChanged) {
            evictPermissionCaches(id);
        }
        return saved;
    }

    @Transactional
    public Permission updateStatus(Integer id, Integer status) {
        if (status == null
                || (status != SystemConstants.STATUS_ENABLED && status != SystemConstants.STATUS_DISABLED)) {
            throw new BusinessException("状态只能是0或1");
        }
        Permission permission = getById(id);
        permission.setStatus(status);
        Permission saved = permissionRepository.save(permission);
        evictPermissionCaches(id);
        return saved;
    }

    @Transactional
    public void delete(Integer id) {
        Permission permission = getById(id);
        if (rolePermissionRepository.existsByPermissionId(id)) {
            throw new BusinessException("该权限已分配给角色，请先解除角色关联");
        }
        permissionRepository.delete(permission);
    }

    public List<Permission> getAllActivePermissions() {
        return permissionRepository.findByStatus(1);
    }

    public List<Permission> getPermissionsByRoleId(Integer roleId) {
        return permissionRepository.findByRoleIds(Collections.singletonList(roleId));
    }

    /**
     * Loads the permissions of several roles with two queries instead of one per role.
     * Returns an empty list for roles without permissions.
     */
    public Map<Integer, List<Permission>> getPermissionsByRoleIds(Collection<Integer> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<RolePermission> relations = rolePermissionRepository.findByRoleIdIn(roleIds);
        if (relations.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<Integer> permissionIds = relations.stream()
                .map(RolePermission::getPermissionId)
                .collect(Collectors.toSet());
        Map<Integer, Permission> permissionsById = permissionRepository.findAllById(permissionIds).stream()
                .collect(Collectors.toMap(Permission::getId, permission -> permission));

        Map<Integer, List<Permission>> result = new HashMap<>();
        for (RolePermission relation : relations) {
            Permission permission = permissionsById.get(relation.getPermissionId());
            if (permission != null) {
                result.computeIfAbsent(relation.getRoleId(), key -> new ArrayList<>()).add(permission);
            }
        }
        result.values().forEach(list -> list.sort(Comparator.comparing(Permission::getId)));
        return result;
    }

    public List<Permission> getPermissionsByIds(Collection<Integer> permissionIds) {
        if (permissionIds == null || permissionIds.isEmpty()) {
            return Collections.emptyList();
        }
        return permissionRepository.findAllById(permissionIds);
    }

    /**
     * Effective permission codes: disabled roles or disabled permissions never grant access.
     */
    public List<String> getPermissionCodesByRoleIds(Collection<Integer> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return Collections.emptyList();
        }
        return permissionRepository.findActiveByRoleIds(roleIds).stream()
                .map(Permission::getPermissionCode)
                .distinct()
                .collect(Collectors.toList());
    }

    @Transactional
    public void assignPermissionsToRole(Integer roleId, List<Integer> permissionIds) {
        // Resolve all permissions first. Deleting the old relations before this
        // validation would make an invalid request depend on transaction rollback.
        List<Permission> permissions;
        if (permissionIds == null || permissionIds.isEmpty()) {
            permissions = Collections.emptyList();
        } else {
            List<Integer> distinctIds = permissionIds.stream()
                    .filter(Objects::nonNull)
                    .distinct()
                    .collect(Collectors.toList());
            permissions = permissionRepository.findAllById(distinctIds);
            if (permissions.size() != distinctIds.size()) {
                throw new BusinessException("存在无效的权限ID");
            }
        }

        List<RolePermission> relations = permissions.stream()
                .map(permission -> {
                    RolePermission relation = new RolePermission();
                    relation.setRoleId(roleId);
                    relation.setPermissionId(permission.getId());
                    return relation;
                })
                .collect(Collectors.toList());
        replaceRolePermissions(roleId, relations);
    }

    /**
     * Adds the scaffold permissions that are missing, without removing anything.
     * Unlike {@link #assignPermissionsByCodesToRole}, permissions granted through
     * the admin UI survive a restart that re-runs the seed data.
     */
    @Transactional
    public void grantPermissionsByCodesToRole(Integer roleId, String[] permissionCodes) {
        if (permissionCodes == null || permissionCodes.length == 0) {
            return;
        }
        Set<String> codes = new HashSet<>();
        Collections.addAll(codes, permissionCodes);
        Set<Integer> existingIds = rolePermissionRepository.findByRoleId(roleId).stream()
                .map(RolePermission::getPermissionId)
                .collect(Collectors.toSet());

        Set<Integer> seenIds = new HashSet<>();
        List<RolePermission> additions = new ArrayList<>();
        for (String code : codes) {
            Permission permission = permissionRepository.findByPermissionCode(code)
                    .orElseThrow(() -> new BusinessException("权限不存在: " + code));
            if (!existingIds.contains(permission.getId()) && seenIds.add(permission.getId())) {
                RolePermission relation = new RolePermission();
                relation.setRoleId(roleId);
                relation.setPermissionId(permission.getId());
                additions.add(relation);
            }
        }
        if (!additions.isEmpty()) {
            rolePermissionRepository.saveAll(additions);
            eventPublisher.publishEvent(new RolePermissionsChangedEvent(roleId));
        }
    }

    @Transactional
    public void assignPermissionsByCodesToRole(Integer roleId, String[] permissionCodes) {
        List<RolePermission> relations;
        if (permissionCodes == null || permissionCodes.length == 0) {
            relations = Collections.emptyList();
        } else {
            HashSet<String> codes = new HashSet<>();
            Collections.addAll(codes, permissionCodes);
            relations = codes.stream()
                    .map(code -> permissionRepository.findByPermissionCode(code)
                            .orElseThrow(() -> new BusinessException("权限不存在: " + code)))
                    .map(permission -> {
                        RolePermission relation = new RolePermission();
                        relation.setRoleId(roleId);
                        relation.setPermissionId(permission.getId());
                        return relation;
                    })
                    .collect(Collectors.toList());
        }
        replaceRolePermissions(roleId, relations);
    }

    /**
     * Applies only the difference between the existing and target permission sets.
     * Unchanged relations are left untouched, so a no-op save does not churn rows
     * or evict permission caches.
     */
    private void replaceRolePermissions(Integer roleId, List<RolePermission> desiredRelations) {
        Set<Integer> desiredIds = desiredRelations.stream()
                .map(RolePermission::getPermissionId)
                .collect(Collectors.toSet());
        Set<Integer> existingIds = rolePermissionRepository.findByRoleId(roleId).stream()
                .map(RolePermission::getPermissionId)
                .collect(Collectors.toSet());

        Set<Integer> addedIds = new HashSet<>(desiredIds);
        addedIds.removeAll(existingIds);
        Set<Integer> removedIds = new HashSet<>(existingIds);
        removedIds.removeAll(desiredIds);

        if (!removedIds.isEmpty()) {
            rolePermissionRepository.deleteByRoleIdAndPermissionIdIn(roleId, removedIds);
        }
        if (!addedIds.isEmpty()) {
            rolePermissionRepository.saveAll(desiredRelations.stream()
                    .filter(relation -> addedIds.contains(relation.getPermissionId()))
                    .collect(Collectors.toList()));
        }
        if (!addedIds.isEmpty() || !removedIds.isEmpty()) {
            eventPublisher.publishEvent(new RolePermissionsChangedEvent(roleId));
        }
    }

    @Transactional
    public void clearRolePermissions(Integer roleId) {
        // Publish before deleting the relation so listeners can still resolve role members.
        eventPublisher.publishEvent(new RolePermissionsChangedEvent(roleId));
        rolePermissionRepository.deleteByRoleId(roleId);
    }

    /**
     * A permission change affects every role that references it. Evict the cached
     * permission snapshot of each affected user.
     */
    private void evictPermissionCaches(Integer permissionId) {
        rolePermissionRepository.findByPermissionId(permissionId).stream()
                .map(RolePermission::getRoleId)
                .distinct()
                .forEach(roleId -> eventPublisher.publishEvent(new RolePermissionsChangedEvent(roleId)));
    }
}
