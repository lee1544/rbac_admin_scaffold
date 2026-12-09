package com.example.rbac.module.auth.service;

import com.example.rbac.common.constant.SystemConstants;
import com.example.rbac.common.event.UserSecurityStateChangedEvent;
import com.example.rbac.common.exception.NotFoundException;
import com.example.rbac.common.exception.UnauthorizedException;
import com.example.rbac.module.auth.dto.LoginRequest;
import com.example.rbac.module.auth.dto.LoginResponse;
import com.example.rbac.module.auth.dto.UpdateProfileRequest;
import com.example.rbac.module.auth.dto.UserInfo;
import com.example.rbac.module.auth.security.JwtTokenProvider;
import com.example.rbac.module.organization.entity.Organization;
import com.example.rbac.module.organization.repository.OrganizationRepository;
import com.example.rbac.module.organization.service.OrganizationService;
import com.example.rbac.module.permission.service.PermissionService;
import com.example.rbac.module.role.service.UserRoleService;
import com.example.rbac.module.user.entity.User;
import com.example.rbac.module.user.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRoleService userRoleService;
    private final PermissionService permissionService;
    private final OrganizationService organizationService;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final LoginAttemptService loginAttemptService;
    private final LoginLogService loginLogService;
    private final ApplicationEventPublisher eventPublisher;

    public AuthService(UserRepository userRepository,
                       OrganizationRepository organizationRepository,
                       UserRoleService userRoleService,
                       PermissionService permissionService,
                       OrganizationService organizationService,
                       PasswordEncoder passwordEncoder,
                       JwtTokenProvider jwtTokenProvider,
                       LoginAttemptService loginAttemptService,
                       LoginLogService loginLogService,
                       ApplicationEventPublisher eventPublisher) {
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.userRoleService = userRoleService;
        this.permissionService = permissionService;
        this.organizationService = organizationService;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.loginAttemptService = loginAttemptService;
        this.loginLogService = loginLogService;
        this.eventPublisher = eventPublisher;
    }

    public LoginResponse login(LoginRequest request, String ip, String userAgent) {
        String username = request.getUsername().trim();
        if (loginAttemptService.isLocked(username, ip)) {
            loginLogService.record(username, null, null, ip, userAgent, false, "账号已临时锁定");
            throw new UnauthorizedException(loginAttemptService.lockedMessage(username, ip));
        }

        Optional<User> existing = userRepository.findByUsername(username);
        if (!existing.isPresent()) {
            boolean locked = loginAttemptService.onFailure(username, ip);
            loginLogService.record(username, null, null, ip, userAgent, false, "用户名或密码错误");
            throw new UnauthorizedException(locked ? loginAttemptService.lockedMessage(username, ip) : "用户名或密码错误");
        }

        User user = existing.get();
        if (!Integer.valueOf(SystemConstants.STATUS_ENABLED).equals(user.getStatus())) {
            loginLogService.record(username, user.getId(), user.getOrgId(), ip, userAgent, false, "账号已被禁用");
            throw new UnauthorizedException("账号已被禁用");
        }
        Optional<Organization> organization = organizationRepository.findById(user.getOrgId());
        if (!organization.isPresent()) {
            loginLogService.record(username, user.getId(), user.getOrgId(), ip, userAgent, false, "所属组织不存在");
            throw new UnauthorizedException("所属组织不存在");
        }
        if (!Integer.valueOf(SystemConstants.STATUS_ENABLED).equals(organization.get().getStatus())) {
            loginLogService.record(username, user.getId(), user.getOrgId(), ip, userAgent, false, "所属组织已被禁用");
            throw new UnauthorizedException("所属组织已被禁用");
        }
        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            boolean locked = loginAttemptService.onFailure(username, ip);
            loginLogService.record(username, user.getId(), user.getOrgId(), ip, userAgent, false,
                    locked ? "密码错误，账号已锁定" : "用户名或密码错误");
            throw new UnauthorizedException(locked ? loginAttemptService.lockedMessage(username, ip) : "用户名或密码错误");
        }

        loginAttemptService.onSuccess(username, ip);
        user.setLastLoginTime(LocalDateTime.now());
        userRepository.save(user);
        loginLogService.record(username, user.getId(), user.getOrgId(), ip, userAgent, true, null);

        String token = jwtTokenProvider.generateToken(
                user.getUsername(), user.getId(), user.getOrgId(), user.getTokenVersion());
        return new LoginResponse(
                token,
                "Bearer",
                jwtTokenProvider.getExpirationSeconds(),
                buildUserInfo(user));
    }

    public UserInfo getUserInfo(Integer userId) {
        User user = findUser(userId);
        return buildUserInfo(user);
    }

    @Transactional
    public UserInfo updateProfile(Integer userId, UpdateProfileRequest request) {
        User user = findUser(userId);
        user.setRealName(request.getRealName().trim());
        userRepository.save(user);
        return buildUserInfo(user);
    }

    /**
     * Invalidates every token issued to this account, including the caller's token.
     */
    @Transactional
    public void logoutAll(Integer userId) {
        User user = findUser(userId);
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);
        eventPublisher.publishEvent(new UserSecurityStateChangedEvent(userId));
    }

    private User findUser(Integer userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("用户不存在"));
    }

    private UserInfo buildUserInfo(User user) {
        List<Integer> roleIds = userRoleService.getRoleIdsByUserId(user.getId());

        UserInfo userInfo = new UserInfo();
        userInfo.setId(user.getId());
        userInfo.setUsername(user.getUsername());
        userInfo.setRealName(user.getRealName());
        userInfo.setOrgId(user.getOrgId());
        userInfo.setOrgName(organizationService.getOrgNameById(user.getOrgId()));
        userInfo.setRoles(userRoleService.getRoleCodesByUserId(user.getId()));
        userInfo.setPermissions(permissionService.getPermissionCodesByRoleIds(roleIds));
        // Kept under the original field name for API compatibility. It now means
        // "must change an initial/reset password".
        userInfo.setFirstLogin(user.isMustChangePassword());
        userInfo.setCreateTime(user.getCreateTime());
        return userInfo;
    }
}
