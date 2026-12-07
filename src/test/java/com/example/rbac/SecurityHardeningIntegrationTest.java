package com.example.rbac;

import com.example.rbac.bootstrap.DataInitializer;
import com.example.rbac.common.constant.SystemConstants;
import com.example.rbac.module.permission.repository.PermissionRepository;
import com.example.rbac.module.role.entity.Role;
import com.example.rbac.module.role.repository.RoleRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Covers the P0 hardening: password changes revoke tokens, the first-login flow is
 * restricted to flagged accounts, system role codes are reserved, and disabled roles
 * stop granting permissions.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityHardeningIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PermissionRepository permissionRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private DataInitializer dataInitializer;

    @Test
    void passwordChangeRevokesOldTokenAndGatesFirstLoginEndpoint() throws Exception {
        String adminToken = login("admin", "admin123");
        String username = unique("pwd");
        int userId = createUser(adminToken, username, "initial123", null);

        String oldToken = login(username, "initial123");
        mockMvc.perform(get("/api/auth/userinfo").header("Authorization", bearer(oldToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.firstLogin").value(true));

        mockMvc.perform(put("/api/users/" + userId + "/password")
                        .header("Authorization", bearer(oldToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"initial123\",\"password\":\"changed123\"}"))
                .andExpect(status().isOk());

        // The token used by the password change itself is revoked as well.
        mockMvc.perform(get("/api/auth/userinfo").header("Authorization", bearer(oldToken)))
                .andExpect(status().isUnauthorized());

        String newToken = login(username, "changed123");
        mockMvc.perform(get("/api/auth/userinfo").header("Authorization", bearer(newToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.firstLogin").value(false));

        // The no-old-password endpoint is only available while the flag is set.
        mockMvc.perform(put("/api/users/" + userId + "/first-login-password")
                        .header("Authorization", bearer(newToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"another123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void systemRoleCodesCannotBeCreatedThroughTheApi() throws Exception {
        String adminToken = login("admin", "admin123");

        mockMvc.perform(post("/api/roles")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleCode\":\"SUPER_ADMIN\",\"roleName\":\"伪造超级管理员\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("系统保留")));
    }

    @Test
    void disabledRoleStopsGrantingPermissions() throws Exception {
        String adminToken = login("admin", "admin123");
        String roleCode = unique("ROLE");
        int roleId = createRole(adminToken, roleCode, "测试角色");
        int permissionId = permissionRepository.findByPermissionCode("org:view").get().getId();

        mockMvc.perform(post("/api/roles/" + roleId + "/permissions")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionIds\":[" + permissionId + "]}"))
                .andExpect(status().isOk());

        String username = unique("roleuser");
        int userId = createUser(adminToken, username, "initial123", Collections.singletonList(roleId));
        String userToken = login(username, "initial123");

        mockMvc.perform(get("/api/auth/userinfo").header("Authorization", bearer(userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.permissions", hasItem("org:view")));

        mockMvc.perform(put("/api/roles/" + roleId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleName\":\"测试角色\",\"status\":0}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/userinfo").header("Authorization", bearer(userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.permissions", not(hasItem("org:view"))));
    }

    @Test
    void failedRoleAssignmentKeepsPreviousRoles() throws Exception {
        String adminToken = login("admin", "admin123");
        String username = unique("keeprole");
        int userId = createUser(adminToken, username, "initial123", null);
        String extraRoleCode = unique("EXTRA");
        int extraRoleId = createRole(adminToken, extraRoleCode, "附加角色");

        // The first role is valid, the second does not exist. Validation must run
        // before the existing assignments are deleted.
        mockMvc.perform(post("/api/users/" + userId + "/roles")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleIds\":[" + extraRoleId + ",999999]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));

        List<String> roleCodes = getRoleCodes(adminToken, userId);
        assertTrue(roleCodes.stream().anyMatch(code -> code.startsWith("ORG_USER_")),
                "the previous default role should still be assigned");
        assertFalse(roleCodes.contains(extraRoleCode),
                "a partially inserted role must be rolled back");
    }

    @Test
    void failedPermissionAssignmentKeepsPreviousPermissions() throws Exception {
        String adminToken = login("admin", "admin123");
        int roleId = createRole(adminToken, unique("PERMROLE"), "权限测试角色");
        int permissionId = permissionRepository.findByPermissionCode("org:view").get().getId();

        mockMvc.perform(post("/api/roles/" + roleId + "/permissions")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionIds\":[" + permissionId + "]}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/roles/" + roleId + "/permissions")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionIds\":[" + permissionId + ",999999]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        MvcResult result = mockMvc.perform(get("/api/roles/" + roleId + "/permissions")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode permissions = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        List<String> codes = new ArrayList<>();
        permissions.forEach(node -> codes.add(node.path("permissionCode").asText()));
        assertTrue(codes.contains("org:view"), "the previous permission should still be assigned");
    }

    @Test
    void roleAssignmentOnlyChangesTheDifference() throws Exception {
        String adminToken = login("admin", "admin123");
        int userId = createUser(adminToken, unique("diffrole"), "initial123", null);
        int defaultRoleId = findRoleId(adminToken, userId, "ORG_USER_");
        String extraRoleCode = unique("EXTRA");
        int extraRoleId = createRole(adminToken, extraRoleCode, "附加角色");

        assignRoles(adminToken, userId, defaultRoleId, extraRoleId);
        List<String> codes = getRoleCodes(adminToken, userId);
        assertTrue(codes.stream().anyMatch(code -> code.startsWith("ORG_USER_")));
        assertTrue(codes.contains(extraRoleCode));

        // Only the default role is removed; the retained extra role must survive.
        assignRoles(adminToken, userId, extraRoleId);
        codes = getRoleCodes(adminToken, userId);
        assertFalse(codes.stream().anyMatch(code -> code.startsWith("ORG_USER_")));
        assertTrue(codes.contains(extraRoleCode));

        // A repeated no-op save keeps the same role.
        assignRoles(adminToken, userId, extraRoleId);
        codes = getRoleCodes(adminToken, userId);
        assertTrue(codes.contains(extraRoleCode));
    }

    @Test
    void permissionAssignmentOnlyChangesTheDifference() throws Exception {
        String adminToken = login("admin", "admin123");
        int roleId = createRole(adminToken, unique("DIFFPERM"), "增量权限角色");
        int orgViewId = permissionRepository.findByPermissionCode("org:view").get().getId();
        int userViewId = permissionRepository.findByPermissionCode("user:view").get().getId();

        assignPermissions(adminToken, roleId, orgViewId);
        assignPermissions(adminToken, roleId, orgViewId, userViewId);
        List<String> codes = getPermissionCodes(adminToken, roleId);
        assertTrue(codes.contains("org:view"));
        assertTrue(codes.contains("user:view"));

        assignPermissions(adminToken, roleId, userViewId);
        codes = getPermissionCodes(adminToken, roleId);
        assertFalse(codes.contains("org:view"));
        assertTrue(codes.contains("user:view"));

        assignPermissions(adminToken, roleId, userViewId);
        codes = getPermissionCodes(adminToken, roleId);
        assertTrue(codes.contains("user:view"));
    }

    @Test
    void disablingAccountRevokesCachedSession() throws Exception {
        String adminToken = login("admin", "admin123");
        String username = unique("disableuser");
        int userId = createUser(adminToken, username, "initial123", null);
        String userToken = login(username, "initial123");

        // Populate the short-lived session cache for this user.
        mockMvc.perform(get("/api/auth/userinfo").header("Authorization", bearer(userToken)))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/users/" + userId + "/status")
                        .param("status", "0")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk());

        // The cached snapshot must be evicted instead of keeping the account usable.
        mockMvc.perform(get("/api/auth/userinfo").header("Authorization", bearer(userToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void userListJoinsOrganizationAndRoleNames() throws Exception {
        String adminToken = login("admin", "admin123");
        String username = unique("listuser");
        int userId = createUser(adminToken, username, "initial123", null);

        MvcResult result = mockMvc.perform(get("/api/users")
                        .param("page", "0")
                        .param("size", "100")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("items");
        JsonNode target = null;
        for (JsonNode item : items) {
            if (item.path("id").asInt() == userId) {
                target = item;
            }
        }
        assertTrue(target != null, "created user should be listed");
        assertFalse(target.path("orgName").asText().trim().isEmpty(), "organization name is resolved");
        assertEquals(1, target.path("roleIds").size());
        assertEquals(target.path("roleIds").size(), target.path("roleNames").size());
        assertFalse(target.path("roleNames").get(0).asText().trim().isEmpty());
    }

    @Test
    void roleListJoinsPermissions() throws Exception {
        String adminToken = login("admin", "admin123");
        int roleId = createRole(adminToken, unique("LISTPERM"), "列表权限角色");
        int orgViewId = permissionRepository.findByPermissionCode("org:view").get().getId();
        assignPermissions(adminToken, roleId, orgViewId);

        MvcResult result = mockMvc.perform(get("/api/roles?page=0&size=100")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("items");
        JsonNode target = null;
        for (JsonNode item : items) {
            if (item.path("id").asInt() == roleId) {
                target = item;
            }
        }
        assertTrue(target != null, "created role should be listed");
        List<String> codes = new ArrayList<>();
        target.path("permissions").forEach(node -> codes.add(node.path("permissionCode").asText()));
        assertTrue(codes.contains("org:view"));
    }

    @Test
    void reinitializationKeepsSuperAdminPermissionsGrantedThroughTheUi() throws Exception {
        String adminToken = login("admin", "admin123");
        String code = unique("ui_perm");
        MvcResult created = mockMvc.perform(post("/api/permissions")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\"" + code
                                + "\",\"permissionName\":\"UI新增权限\",\"status\":1}"))
                .andExpect(status().isOk())
                .andReturn();
        int permissionId = objectMapper.readTree(created.getResponse().getContentAsString())
                .path("data").path("id").asInt();

        Role superAdmin = roleRepository
                .findByRoleCodeAndOrgIdIsNull(SystemConstants.SUPER_ADMIN_ROLE_CODE).get();
        assignPermissions(adminToken, superAdmin.getId(), permissionId);

        // Simulate a restart: seed data runs again on every startup.
        dataInitializer.run(new DefaultApplicationArguments(new String[0]));

        List<String> codes = getPermissionCodes(adminToken, superAdmin.getId());
        assertTrue(codes.contains(code), "UI-granted permission must survive re-initialization");
        assertTrue(codes.contains("user:create"), "scaffold permissions must still be present");
    }

    private int findRoleId(String adminToken, int userId, String roleCodePrefix) throws Exception {
        for (JsonNode role : getRoles(adminToken, userId)) {
            if (role.path("roleCode").asText().startsWith(roleCodePrefix)) {
                return role.path("id").asInt();
            }
        }
        throw new AssertionError("role not found: " + roleCodePrefix);
    }

    private void assignRoles(String adminToken, int userId, int... roleIds) throws Exception {
        StringBuilder body = new StringBuilder("{\"roleIds\":[");
        for (int i = 0; i < roleIds.length; i++) {
            if (i > 0) {
                body.append(',');
            }
            body.append(roleIds[i]);
        }
        body.append("]}");
        mockMvc.perform(post("/api/users/" + userId + "/roles")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.toString()))
                .andExpect(status().isOk());
    }

    private void assignPermissions(String adminToken, int roleId, int... permissionIds) throws Exception {
        StringBuilder body = new StringBuilder("{\"permissionIds\":[");
        for (int i = 0; i < permissionIds.length; i++) {
            if (i > 0) {
                body.append(',');
            }
            body.append(permissionIds[i]);
        }
        body.append("]}");
        mockMvc.perform(post("/api/roles/" + roleId + "/permissions")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.toString()))
                .andExpect(status().isOk());
    }

    private JsonNode getRoles(String adminToken, int userId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/users/" + userId + "/roles")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private List<String> getRoleCodes(String adminToken, int userId) throws Exception {
        List<String> codes = new ArrayList<>();
        getRoles(adminToken, userId).forEach(node -> codes.add(node.path("roleCode").asText()));
        return codes;
    }

    private List<String> getPermissionCodes(String adminToken, int roleId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/roles/" + roleId + "/permissions")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        List<String> codes = new ArrayList<>();
        objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data")
                .forEach(node -> codes.add(node.path("permissionCode").asText()));
        return codes;
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("token").asText();
    }

    private int createUser(String adminToken, String username, String password, java.util.List<Integer> roleIds)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("username", username);
        body.put("password", password);
        body.put("realName", "测试用户");
        body.put("roleIds", roleIds);
        MvcResult result = mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        return data.path("id").asInt();
    }

    private int createRole(String adminToken, String roleCode, String roleName) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("roleCode", roleCode);
        body.put("roleName", roleName);
        body.put("status", 1);
        MvcResult result = mockMvc.perform(post("/api/roles")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        return data.path("id").asInt();
    }

    private String unique(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
