package com.example.rbac.module.role.service;

import com.example.rbac.common.constant.SystemConstants;
import com.example.rbac.module.role.entity.Role;
import com.example.rbac.module.role.repository.RoleRepository;
import com.example.rbac.module.role.repository.UserRoleRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class UserRoleService {

    private final UserRoleRepository userRoleRepository;
    private final RoleRepository roleRepository;

    public UserRoleService(UserRoleRepository userRoleRepository, RoleRepository roleRepository) {
        this.userRoleRepository = userRoleRepository;
        this.roleRepository = roleRepository;
    }

    public List<Integer> getRoleIdsByUserId(Integer userId) {
        return userRoleRepository.findRoleIdsByUserId(userId);
    }

    public List<Role> getRolesByUserId(Integer userId) {
        return roleRepository.findAllById(getRoleIdsByUserId(userId));
    }

    /**
     * Disabled roles are ignored by authorization and are not shown as effective roles.
     */
    public List<Role> getEnabledRolesByUserId(Integer userId) {
        return getRolesByUserId(userId).stream()
                .filter(role -> Integer.valueOf(SystemConstants.STATUS_ENABLED).equals(role.getStatus()))
                .collect(Collectors.toList());
    }

    public List<String> getRoleCodesByUserId(Integer userId) {
        return getEnabledRolesByUserId(userId).stream()
                .map(Role::getRoleCode)
                .collect(Collectors.toList());
    }

    /**
     * Only the global SUPER_ADMIN role (orgId = null, enabled) grants super administration.
     * Checking the role code alone would let an organization-scoped role with the same
     * code escalate privileges.
     */
    public boolean isSuperAdmin(Integer userId) {
        return getEnabledRolesByUserId(userId).stream()
                .anyMatch(role -> role.getOrgId() == null
                        && SystemConstants.SUPER_ADMIN_ROLE_CODE.equals(role.getRoleCode()));
    }

    public boolean isOrgAdmin(Integer userId, Integer orgId) {
        String orgAdminCode = SystemConstants.ORG_ADMIN_ROLE_CODE_PREFIX + orgId;
        return getRoleCodesByUserId(userId).contains(orgAdminCode);
    }

    public UserRoleInfo getUserRoleInfo(Integer userId, Integer orgId) {
        List<String> roleCodes = getRoleCodesByUserId(userId);
        boolean superAdmin = roleCodes.contains(SystemConstants.SUPER_ADMIN_ROLE_CODE);
        boolean orgAdmin = roleCodes.contains(SystemConstants.ORG_ADMIN_ROLE_CODE_PREFIX + orgId);
        return new UserRoleInfo(superAdmin, orgAdmin);
    }

    public static class UserRoleInfo {
        private final boolean superAdmin;
        private final boolean orgAdmin;

        public UserRoleInfo(boolean superAdmin, boolean orgAdmin) {
            this.superAdmin = superAdmin;
            this.orgAdmin = orgAdmin;
        }

        public boolean isSuperAdmin() {
            return superAdmin;
        }

        public boolean isOrgAdmin() {
            return orgAdmin;
        }
    }
}
