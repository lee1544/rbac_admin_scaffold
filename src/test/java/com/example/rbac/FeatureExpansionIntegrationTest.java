package com.example.rbac;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Covers the self-service profile, batch user operations, login logging,
 * operation auditing and "logout all devices" flows.
 */
@SpringBootTest
@AutoConfigureMockMvc
class FeatureExpansionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void profileUpdateOnlyChangesOwnRealName() throws Exception {
        String adminToken = login("admin", "admin123");

        MvcResult before = mockMvc.perform(get("/api/auth/profile")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode beforeData = data(before);
        String originalName = beforeData.path("realName").asText();
        int originalOrgId = beforeData.path("orgId").asInt();

        // ASCII keeps the assertion independent of MockMvc's response charset handling.
        mockMvc.perform(put("/api/auth/profile")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"realName\":\"Integration Admin\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.realName").value("Integration Admin"));

        MvcResult after = mockMvc.perform(get("/api/auth/profile")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode afterData = data(after);
        assertEquals("Integration Admin", afterData.path("realName").asText());
        assertEquals(originalOrgId, afterData.path("orgId").asInt(), "profile update must not move the user");
        assertFalse(originalName.isEmpty());
    }

    @Test
    void batchStatusAndDeleteValidateTheWholeSelection() throws Exception {
        String adminToken = login("admin", "admin123");
        int first = createUser(adminToken, unique("batch_a"), "initial123");
        int second = createUser(adminToken, unique("batch_b"), "initial123");

        mockMvc.perform(post("/api/users/batch/status")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[" + first + "," + second + "],\"status\":0}"))
                .andExpect(status().isOk());

        assertEquals(0, userStatus(adminToken, first));
        assertEquals(0, userStatus(adminToken, second));

        mockMvc.perform(post("/api/users/batch/status")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[" + first + "," + second + "],\"status\":1}"))
                .andExpect(status().isOk());

        assertEquals(1, userStatus(adminToken, first));
        assertEquals(1, userStatus(adminToken, second));

        mockMvc.perform(post("/api/users/batch/delete")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[" + second + "]}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/users/" + second)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void failedLoginIsRecordedAndVisibleToAdministrators() throws Exception {
        String username = unique("failed_login");
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());

        String adminToken = login("admin", "admin123");
        MvcResult result = mockMvc.perform(get("/api/login-logs?page=0&size=50&username=" + username)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = data(result).path("items");
        assertTrue(items.size() >= 1, "failed login should be recorded");
        assertEquals(username, items.get(0).path("username").asText());
        assertFalse(items.get(0).path("success").asBoolean());
        assertFalse(items.get(0).path("failureReason").asText().isEmpty());
    }

    @Test
    void repeatedFailuresTemporarilyLockTheAccount() throws Exception {
        String adminToken = login("admin", "admin123");
        String username = unique("locked");
        createUser(adminToken, username, "initial123");

        for (int attempt = 0; attempt < 5; attempt++) {
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"" + username + "\",\"password\":\"wrong-password\"}"))
                    .andExpect(status().isUnauthorized());
        }

        // Even the correct password is rejected while the temporary lock is active.
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"initial123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message", containsString("锁定")));
    }

    @Test
    void loginLogsRequireTheDedicatedPermission() throws Exception {
        String adminToken = login("admin", "admin123");
        String username = unique("log_viewer");
        createUser(adminToken, username, "initial123");
        String userToken = login(username, "initial123");

        mockMvc.perform(get("/api/login-logs")
                        .header("Authorization", bearer(userToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void auditedOperationIsStoredWithMaskedSecrets() throws Exception {
        String adminToken = login("admin", "admin123");
        String username = unique("audited");
        String password = "secret-" + UUID.randomUUID().toString().substring(0, 8);
        createUser(adminToken, username, password);

        MvcResult result = mockMvc.perform(get("/api/audit-logs")
                        .param("page", "0")
                        .param("size", "50")
                        .param("module", "用户管理")
                        .param("action", "创建用户")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = data(result).path("items");
        JsonNode target = null;
        for (JsonNode item : items) {
            if (item.path("requestParams").asText().contains(username)) {
                target = item;
                break;
            }
        }
        assertNotNull(target, "create-user operation should be audited");
        assertTrue(target.path("success").asBoolean());
        assertEquals("admin", target.path("username").asText());
        assertFalse(target.path("requestParams").asText().contains(password),
                "password must not be written to the audit log");
    }

    @Test
    void logoutAllRevokesEveryExistingToken() throws Exception {
        String adminToken = login("admin", "admin123");
        String username = unique("logout_all");
        createUser(adminToken, username, "initial123");
        String userToken = login(username, "initial123");

        mockMvc.perform(get("/api/auth/userinfo")
                        .header("Authorization", bearer(userToken)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/logout-all")
                        .header("Authorization", bearer(userToken)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/userinfo")
                        .header("Authorization", bearer(userToken)))
                .andExpect(status().isUnauthorized());
    }

    private int userStatus(String adminToken, int userId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/users/" + userId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        return data(result).path("status").asInt();
    }

    private int createUser(String adminToken, String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password
                                + "\",\"realName\":\"测试用户\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return data(result).path("id").asInt();
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return data(result).path("token").asText();
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private String unique(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
