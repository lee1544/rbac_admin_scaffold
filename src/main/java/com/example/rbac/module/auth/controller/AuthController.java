package com.example.rbac.module.auth.controller;

import com.example.rbac.common.api.ApiResponse;
import com.example.rbac.common.audit.AuditLog;
import com.example.rbac.common.security.UserContext;
import com.example.rbac.common.util.RequestUtils;
import com.example.rbac.module.auth.dto.LoginRequest;
import com.example.rbac.module.auth.dto.LoginResponse;
import com.example.rbac.module.auth.dto.UpdateProfileRequest;
import com.example.rbac.module.auth.dto.UserInfo;
import com.example.rbac.module.auth.security.JwtTokenBlacklist;
import com.example.rbac.module.auth.service.AuthService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final JwtTokenBlacklist jwtTokenBlacklist;

    public AuthController(AuthService authService, JwtTokenBlacklist jwtTokenBlacklist) {
        this.authService = authService;
        this.jwtTokenBlacklist = jwtTokenBlacklist;
    }

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request,
                                            HttpServletRequest httpRequest) {
        return ApiResponse.success(authService.login(
                request, RequestUtils.clientIp(httpRequest), RequestUtils.userAgent(httpRequest)));
    }

    @GetMapping("/userinfo")
    public ApiResponse<UserInfo> getUserInfo() {
        return ApiResponse.success(authService.getUserInfo(UserContext.getCurrentUserId()));
    }

    @GetMapping("/profile")
    public ApiResponse<UserInfo> getProfile() {
        return ApiResponse.success(authService.getUserInfo(UserContext.getCurrentUserId()));
    }

    @AuditLog(module = "个人中心", action = "更新个人资料")
    @PutMapping("/profile")
    public ApiResponse<UserInfo> updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        return ApiResponse.success(authService.updateProfile(UserContext.getCurrentUserId(), request));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest request) {
        String bearer = request.getHeader("Authorization");
        if (bearer != null && bearer.startsWith("Bearer ")) {
            jwtTokenBlacklist.invalidate(bearer.substring(7));
        }
        return ApiResponse.success("已退出登录");
    }

    @AuditLog(module = "个人中心", action = "退出所有设备")
    @PostMapping("/logout-all")
    public ApiResponse<Void> logoutAll() {
        authService.logoutAll(UserContext.getCurrentUserId());
        return ApiResponse.success("已退出所有设备，请重新登录");
    }
}
