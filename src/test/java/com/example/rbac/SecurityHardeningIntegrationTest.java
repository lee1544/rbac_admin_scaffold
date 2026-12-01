package com.example.rbac;

import com.example.rbac.module.permission.repository.PermissionRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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

    private List<String> getRoleCodes(String adminToken, int userId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/users/" + userId + "/roles")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode roles = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        List<String> codes = new ArrayList<>();
        roles.forEach(node -> codes.add(node.path("roleCode").asText()));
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
