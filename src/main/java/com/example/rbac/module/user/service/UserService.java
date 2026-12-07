package com.example.rbac.module.user.service;

import com.example.rbac.common.constant.SystemConstants;
import com.example.rbac.common.event.UserPermissionsChangedEvent;
import com.example.rbac.common.event.UserSecurityStateChangedEvent;
import com.example.rbac.common.exception.BusinessException;
import com.example.rbac.common.exception.ForbiddenException;
import com.example.rbac.common.exception.NotFoundException;
import com.example.rbac.module.organization.entity.Organization;
import com.example.rbac.module.organization.repository.OrganizationRepository;
import com.example.rbac.module.permission.service.PermissionService;
import com.example.rbac.module.role.entity.Role;
import com.example.rbac.module.role.entity.UserRole;
import com.example.rbac.module.role.repository.RoleRepository;
import com.example.rbac.module.role.repository.UserRoleRepository;
import com.example.rbac.module.role.service.UserRoleService;
import com.example.rbac.module.user.dto.CreateUserRequest;
import com.example.rbac.module.user.dto.UpdateUserRequest;
import com.example.rbac.module.user.entity.User;
import com.example.rbac.module.user.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final UserRoleService userRoleService;
    private final PermissionService permissionService;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;

    public UserService(UserRepository userRepository,
                       OrganizationRepository organizationRepository,
                       RoleRepository roleRepository,
                       UserRoleRepository userRoleRepository,
                       UserRoleService userRoleService,
                       PermissionService permissionService,
                       PasswordEncoder passwordEncoder,
                       ApplicationEventPublisher eventPublisher) {
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.userRoleService = userRoleService;
        this.permissionService = permissionService;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public User createUser(Integer orgId, CreateUserRequest request, Integer currentUserId) {
        checkRoleGrantScope(request.getRoleIds(), currentUserId);
        return createUser(orgId, request.getUsername(), request.getPassword(),
                request.getRealName(), request.getRoleIds());
    }

    /**
     * Low-level creation used by both the user API and organization provisioning.
     */
    @Transactional
    public User createUser(Integer orgId,
                           String username,
                           String rawPassword,
                           String realName,
                           List<Integer> roleIds) {
        if (orgId == null) {
            throw new BusinessException("组织不能为空");
        }
        String normalizedUsername = username.trim();
        if (userRepository.existsByUsername(normalizedUsername)) {
            throw new BusinessException("用户名已存在");
        }

        // Resolve and validate roles before inserting anything, so invalid input
        // never leaves a half-created account or a partially assigned role set.
        List<Role> roles = resolveRolesForNewUser(orgId, roleIds);

        User user = new User();
        user.setUsername(normalizedUsername);
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setRealName(realName);
        user.setOrgId(orgId);
        user.setStatus(SystemConstants.STATUS_ENABLED);
        user.setMustChangePassword(true);
        userRepository.save(user);

        saveUserRoles(user.getId(), roles);
        return user;
    }

    /**
     * Super administrators may inspect another organization by passing orgId.
     */
    public Integer resolveTargetOrgId(Integer currentUserId, Integer currentOrgId, Integer requestedOrgId) {
        if (requestedOrgId == null || requestedOrgId.equals(currentOrgId)) {
            return currentOrgId;
        }
        if (!userRoleService.isSuperAdmin(currentUserId)) {
            throw new ForbiddenException("无权查看其他组织的用户");
        }
        return requestedOrgId;
    }

    public Page<User> getUsers(Integer orgId, String realName, Integer status, Pageable pageable) {
        Page<User> page = userRepository.search(orgId, realName, status, pageable);
        fillTransientFields(page.getContent());
        return page;
    }

    public User getUserById(Integer userId, Integer currentUserId, Integer currentOrgId) {
        User user = findUser(userId);
        checkOrgAccess(user, currentUserId, currentOrgId);
        fillTransientFields(Collections.singletonList(user));
        return user;
    }

    @Transactional
    public User updateUser(Integer userId,
                           UpdateUserRequest request,
                           Integer currentUserId,
                           Integer currentOrgId) {
        User user = findUser(userId);
        checkOrgAccess(user, currentUserId, currentOrgId);
        if (request.getRealName() != null) {
            user.setRealName(request.getRealName().trim());
        }
        if (request.getStatus() != null) {
            validateStatus(request.getStatus());
            applyStatus(user, request.getStatus());
        }
        return userRepository.save(user);
    }

    @Transactional
    public User updateUserStatus(Integer userId,
                                 Integer status,
                                 Integer currentUserId,
                                 Integer currentOrgId) {
        validateStatus(status);
        User user = findUser(userId);
        checkOrgAccess(user, currentUserId, currentOrgId);
        applyStatus(user, status);
        return userRepository.save(user);
    }

    @Transactional
    public User updateUserPassword(Integer userId, String oldPassword, String newPassword) {
        User user = findUser(userId);
        if (!passwordEncoder.matches(oldPassword, user.getPassword())) {
            throw new BusinessException("旧密码错误");
        }
        if (oldPassword.equals(newPassword)) {
            throw new BusinessException("新密码不能与旧密码相同");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        revokeTokens(user);
        return userRepository.save(user);
    }

    @Transactional
    public User updateFirstLoginPassword(Integer userId, String newPassword) {
        User user = findUser(userId);
        if (!user.isMustChangePassword()) {
            throw new BusinessException("当前账号不需要通过首次登录流程修改密码");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        revokeTokens(user);
        return userRepository.save(user);
    }

    @Transactional
    public User resetUserPassword(Integer userId, Integer currentUserId, Integer currentOrgId) {
        User user = findUser(userId);
        checkOrgAccess(user, currentUserId, currentOrgId);
        user.setPassword(passwordEncoder.encode(SystemConstants.DEFAULT_SYSTEM_PASSWORD));
        user.setMustChangePassword(true);
        revokeTokens(user);
        userRepository.save(user);
        eventPublisher.publishEvent(new UserPermissionsChangedEvent(userId));
        return user;
    }

    @Transactional
    public void deleteUser(Integer userId, Integer currentUserId, Integer currentOrgId) {
        User user = findUser(userId);
        checkOrgAccess(user, currentUserId, currentOrgId);
        if (userId.equals(currentUserId)) {
            throw new BusinessException("不能删除当前登录用户");
        }
        if (userRoleService.isSuperAdmin(userId)) {
            throw new BusinessException("超级管理员不能删除");
        }
        userRoleRepository.deleteByUserId(userId);
        userRepository.delete(user);
        eventPublisher.publishEvent(new UserPermissionsChangedEvent(userId));
        eventPublisher.publishEvent(new UserSecurityStateChangedEvent(userId));
    }

    /**
     * Batch status changes validate every target before mutating any of them, so a
     * rejected request cannot leave the selection half-updated.
     */
    @Transactional
    public void batchUpdateStatus(List<Integer> userIds,
                                  Integer status,
                                  Integer currentUserId,
                                  Integer currentOrgId) {
        validateStatus(status);
        List<User> users = loadUsersForBatch(userIds, currentUserId, currentOrgId);
        if (Integer.valueOf(SystemConstants.STATUS_DISABLED).equals(status)) {
            for (User user : users) {
                if (user.getId().equals(currentUserId)) {
                    throw new BusinessException("不能禁用当前登录用户");
                }
            }
        }
        for (User user : users) {
            applyStatus(user, status);
            userRepository.save(user);
        }
    }

    @Transactional
    public void batchDeleteUsers(List<Integer> userIds, Integer currentUserId, Integer currentOrgId) {
        List<User> users = loadUsersForBatch(userIds, currentUserId, currentOrgId);
        for (User user : users) {
            if (user.getId().equals(currentUserId)) {
                throw new BusinessException("不能删除当前登录用户");
            }
            if (userRoleService.isSuperAdmin(user.getId())) {
                throw new BusinessException("超级管理员不能删除");
            }
        }
        for (User user : users) {
            userRoleRepository.deleteByUserId(user.getId());
            userRepository.delete(user);
            eventPublisher.publishEvent(new UserPermissionsChangedEvent(user.getId()));
            eventPublisher.publishEvent(new UserSecurityStateChangedEvent(user.getId()));
        }
    }

    private List<User> loadUsersForBatch(List<Integer> userIds,
                                         Integer currentUserId,
                                         Integer currentOrgId) {
        if (userIds == null) {
            throw new BusinessException("请选择用户");
        }
        List<Integer> distinctIds = userIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (distinctIds.isEmpty()) {
            throw new BusinessException("请选择用户");
        }
        List<User> users = distinctIds.stream()
                .map(this::findUser)
                .collect(Collectors.toList());
        users.forEach(user -> checkOrgAccess(user, currentUserId, currentOrgId));
        return users;
    }

    @Transactional
    public void assignRolesToUser(Integer userId,
                                  List<Integer> roleIds,
                                  Integer currentUserId,
                                  Integer currentOrgId) {
        User user = findUser(userId);
        boolean currentIsSuperAdmin = userRoleService.isSuperAdmin(currentUserId);
        if (!currentIsSuperAdmin && !Objects.equals(user.getOrgId(), currentOrgId)) {
            throw new ForbiddenException("无权操作其他组织的用户");
        }
        if (userRoleService.isSuperAdmin(userId) && !currentIsSuperAdmin) {
            throw new ForbiddenException("无权修改超级管理员的角色");
        }
        // Validate every requested role before touching the current assignments.
        // A failing request must never leave the user with a partial role set.
        List<Role> roles = validateAssignableRoles(user.getOrgId(), roleIds);
        Set<Integer> targetRoleIds = roles.stream()
                .map(Role::getId)
                .collect(Collectors.toSet());
        Set<Integer> existingRoleIds = new HashSet<>(userRoleRepository.findRoleIdsByUserId(userId));

        Set<Integer> addedRoleIds = new HashSet<>(targetRoleIds);
        addedRoleIds.removeAll(existingRoleIds);
        Set<Integer> removedRoleIds = new HashSet<>(existingRoleIds);
        removedRoleIds.removeAll(targetRoleIds);

        // Only newly granted roles need the grant-scope check; revoking is always safe.
        checkRoleGrantScope(addedRoleIds, currentUserId);

        if (!removedRoleIds.isEmpty()) {
            userRoleRepository.deleteByUserIdAndRoleIdIn(userId, removedRoleIds);
        }
        if (!addedRoleIds.isEmpty()) {
            saveUserRoles(userId, roles.stream()
                    .filter(role -> addedRoleIds.contains(role.getId()))
                    .collect(Collectors.toList()));
        }
        if (!addedRoleIds.isEmpty() || !removedRoleIds.isEmpty()) {
            eventPublisher.publishEvent(new UserPermissionsChangedEvent(userId));
        }
    }

    public List<Role> getUserRoles(Integer userId, Integer currentUserId, Integer currentOrgId) {
        User user = findUser(userId);
        checkOrgAccess(user, currentUserId, currentOrgId);
        List<Integer> roleIds = userRoleRepository.findRoleIdsByUserId(userId);
        if (roleIds.isEmpty()) {
            return Collections.emptyList();
        }
        return roleRepository.findAllById(roleIds);
    }

    private List<Role> resolveRolesForNewUser(Integer orgId, List<Integer> roleIds) {
        if (roleIds != null && !roleIds.isEmpty()) {
            return validateAssignableRoles(orgId, roleIds);
        }
        return roleRepository
                .findByRoleCodeAndOrgId(SystemConstants.ORG_USER_ROLE_CODE_PREFIX + orgId, orgId)
                .map(Collections::singletonList)
                .orElse(Collections.emptyList());
    }

    /**
     * Loads and validates all requested roles in one query. Validation happens
     * before any delete/insert so callers can safely replace an existing role set.
     */
    private List<Role> validateAssignableRoles(Integer orgId, List<Integer> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<Integer> distinctIds = roleIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        List<Role> roles = roleRepository.findAllById(distinctIds);
        if (roles.size() != distinctIds.size()) {
            Set<Integer> foundIds = roles.stream().map(Role::getId).collect(Collectors.toSet());
            List<Integer> missingIds = distinctIds.stream()
                    .filter(id -> !foundIds.contains(id))
                    .collect(Collectors.toList());
            throw new NotFoundException("角色不存在: " + missingIds);
        }
        for (Role role : roles) {
            if (!orgId.equals(role.getOrgId())) {
                throw new BusinessException("角色不属于该用户所在组织: " + role.getRoleName());
            }
            if (!Integer.valueOf(SystemConstants.STATUS_ENABLED).equals(role.getStatus())) {
                throw new BusinessException("角色已禁用，不能分配: " + role.getRoleName());
            }
        }
        return roles;
    }

    private void saveUserRoles(Integer userId, List<Role> roles) {
        for (Role role : roles) {
            UserRole userRole = new UserRole();
            userRole.setUserId(userId);
            userRole.setRoleId(role.getId());
            userRoleRepository.save(userRole);
        }
    }

    private void checkOrgAccess(User user, Integer currentUserId, Integer currentOrgId) {
        if (userRoleService.isSuperAdmin(currentUserId)) {
            return;
        }
        if (!Objects.equals(user.getOrgId(), currentOrgId)) {
            throw new ForbiddenException("无权操作其他组织的用户");
        }
        if (userRoleService.isSuperAdmin(user.getId())) {
            throw new ForbiddenException("无权操作超级管理员");
        }
    }

    private User findUser(Integer userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("用户不存在"));
    }

    /**
     * Bumps the token version and evicts the cached account snapshot of this
     * instance. Other instances pick the change up when their short TTL expires.
     */
    private void revokeTokens(User user) {
        user.setTokenVersion(user.getTokenVersion() + 1);
        eventPublisher.publishEvent(new UserSecurityStateChangedEvent(user.getId()));
    }

    /**
     * Disabling/re-enabling an account invalidates tokens issued before the change.
     */
    private void applyStatus(User user, Integer status) {
        if (!Objects.equals(user.getStatus(), status)) {
            user.setStatus(status);
            revokeTokens(user);
        }
    }

    /**
     * Non-super administrators can only assign roles whose effective permissions they
     * already hold, so they cannot grant themselves or a puppet account more rights.
     */
    private void checkRoleGrantScope(Collection<Integer> roleIds, Integer currentUserId) {
        if (roleIds == null || roleIds.isEmpty() || userRoleService.isSuperAdmin(currentUserId)) {
            return;
        }
        Set<String> owned = new HashSet<>(permissionService.getPermissionCodesByRoleIds(
                userRoleService.getRoleIdsByUserId(currentUserId)));
        List<Integer> targetRoleIds = roleIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        List<String> unauthorized = permissionService.getPermissionCodesByRoleIds(targetRoleIds).stream()
                .filter(code -> !owned.contains(code))
                .distinct()
                .collect(Collectors.toList());
        if (!unauthorized.isEmpty()) {
            throw new ForbiddenException("无权分配包含未持有权限的角色: " + String.join(", ", unauthorized));
        }
    }

    /**
     * Populates display-only fields used by the admin console tables. Organizations,
     * role relations and role names are resolved with batch queries so rendering a
     * page of users costs a fixed number of queries instead of three per row.
     */
    private void fillTransientFields(List<User> users) {
        if (users == null || users.isEmpty()) {
            return;
        }
        Set<Integer> orgIds = users.stream()
                .map(User::getOrgId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Integer, String> orgNames = orgIds.isEmpty()
                ? Collections.emptyMap()
                : organizationRepository.findAllById(orgIds).stream()
                        .collect(Collectors.toMap(Organization::getId, Organization::getOrgName));

        List<Integer> userIds = users.stream()
                .map(User::getId)
                .collect(Collectors.toList());
        List<UserRole> userRoles = userRoleRepository.findByUserIdIn(userIds);
        Map<Integer, List<Integer>> roleIdsByUser = userRoles.stream()
                .collect(Collectors.groupingBy(UserRole::getUserId,
                        Collectors.mapping(UserRole::getRoleId, Collectors.toList())));

        Set<Integer> roleIds = userRoles.stream()
                .map(UserRole::getRoleId)
                .collect(Collectors.toSet());
        Map<Integer, String> roleNamesById = roleIds.isEmpty()
                ? Collections.emptyMap()
                : roleRepository.findAllById(roleIds).stream()
                        .collect(Collectors.toMap(Role::getId, Role::getRoleName));

        for (User user : users) {
            user.setOrgName(orgNames.getOrDefault(user.getOrgId(), "未知组织"));
            List<Integer> assignedRoleIds = roleIdsByUser.getOrDefault(user.getId(), Collections.emptyList());
            user.setRoleIds(assignedRoleIds);
            user.setRoleNames(assignedRoleIds.stream()
                    .map(roleNamesById::get)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList()));
        }
    }

    private void validateStatus(Integer status) {
        if (status == null || (status != SystemConstants.STATUS_ENABLED && status != SystemConstants.STATUS_DISABLED)) {
            throw new BusinessException("状态只能是0或1");
        }
    }
}
