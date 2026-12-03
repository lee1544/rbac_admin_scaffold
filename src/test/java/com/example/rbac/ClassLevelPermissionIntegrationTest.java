package com.example.rbac;

import com.example.rbac.common.security.RequirePermission;
import com.example.rbac.module.permission.repository.PermissionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A class annotated with {@link RequirePermission} must protect every method, a
 * method annotation must override it, and revoking a permission must invalidate
 * the cached snapshot used by the JWT filter.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ClassLevelPermissionIntegrationTest.ClassScopedController.class)
class ClassLevelPermissionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PermissionRepository permissionRepository;

    @RestController
    @RequestMapping("/api/class-scope-test")
    @RequirePermission("permission:view")
    static class ClassScopedController {

        @GetMapping("/from-class")
        String fromClass() {
            return "ok";
        }

        @GetMapping("/from-method")
        @RequirePermission("permission:delete")
        String fromMethod() {
            return "ok";
        }
    }

    @Test
    void classLevelAnnotationIsEnforcedAndMethodLevelOverridesIt() throws Exception {
        String adminToken = login("admin", "admin123");
        int viewId = permissionRepository.findByPermissionCode("permission:view").get().getId();
        int roleId = createRole(adminToken, unique("CLS"), "类级权限角色");
        assignPermissions(adminToken, roleId, viewId);

        String username = unique("clsuser");
        int userId = createUser(adminToken, username, "initial123", Collections.singletonList(roleId));
        String userToken = login(username, "initial123");

        // The class-level annotation grants access to methods without their own annotation.
        mockMvc.perform(get("/api/class-scope-test/from-class")
                        .header("Authorization", bearer(userToken)))
                .andExpect(status().isOk());

        // The method-level annotation wins over the class-level one.
        mockMvc.perform(get("/api/class-scope-test/from-method")
                        .header("Authorization", bearer(userToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // A user without permission:view is rejected by the class-level annotation.
        String outsider = unique("clsout");
        createUser(adminToken, outsider, "initial123", null);
        String outsiderToken = login(outsider, "initial123");
        mockMvc.perform(get("/api/class-scope-test/from-class")
                        .header("Authorization", bearer(outsiderToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void revokingRolePermissionEvictsCachedPermissions() throws Exception {
        String adminToken = login("admin", "admin123");
        int viewId = permissionRepository.findByPermissionCode("permission:view").get().getId();
        int roleId = createRole(adminToken, unique("EVICT"), "缓存回收角色");
        assignPermissions(adminToken, roleId, viewId);

        String username = unique("evictuser");
        createUser(adminToken, username, "initial123", Collections.singletonList(roleId));
        String userToken = login(username, "initial123");

        mockMvc.perform(get("/api/class-scope-test/from-class")
                        .header("Authorization", bearer(userToken)))
                .andExpect(status().isOk());

        assignPermissions(adminToken, roleId); // empty set removes the only permission

        mockMvc.perform(get("/api/class-scope-test/from-class")
                        .header("Authorization", bearer(userToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void deletingRoleEvictsMembersCachedPermissions() throws Exception {
        String adminToken = login("admin", "admin123");
        int viewId = permissionRepository.findByPermissionCode("permission:view").get().getId();
        int roleId = createRole(adminToken, unique("DELROLE"), "待删除角色");
        assignPermissions(adminToken, roleId, viewId);

        String username = unique("deluser");
        createUser(adminToken, username, "initial123", Collections.singletonList(roleId));
        String userToken = login(username, "initial123");

        mockMvc.perform(get("/api/class-scope-test/from-class")
                        .header("Authorization", bearer(userToken)))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/roles/" + roleId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk());

        // The member list must have been snapshotted before the user_role rows were
        // deleted; otherwise this request would still see the cached permission.
        mockMvc.perform(get("/api/class-scope-test/from-class")
                        .header("Authorization", bearer(userToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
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
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("id").asInt();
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

    private int createUser(String adminToken, String username, String password,
                           java.util.List<Integer> roleIds) throws Exception {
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
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("id").asInt();
    }

    private String unique(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
