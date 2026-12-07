package com.example.rbac.common.audit;

import com.example.rbac.common.util.RequestUtils;
import com.example.rbac.module.audit.entity.AuditLogRecord;
import com.example.rbac.module.audit.service.AuditLogService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.validation.BindingResult;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Aspect
@Component
public class AuditLogAspect {

    private static final Logger log = LoggerFactory.getLogger(AuditLogAspect.class);
    private static final int PARAMS_MAX_LENGTH = 2000;
    private static final int ERROR_MAX_LENGTH = 500;
    private static final Pattern SENSITIVE_JSON = Pattern.compile(
            "(?i)(\"[^\"]*(?:password|token|secret)[^\"]*\"\\s*:\\s*)\"[^\"]*\"");

    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;

    public AuditLogAspect(AuditLogService auditLogService, ObjectMapper objectMapper) {
        this.auditLogService = auditLogService;
        this.objectMapper = objectMapper;
    }

    @Around("@annotation(auditLog)")
    public Object recordOperation(ProceedingJoinPoint joinPoint, AuditLog auditLog) throws Throwable {
        long startedAt = System.currentTimeMillis();
        boolean success = false;
        String errorMessage = null;
        try {
            Object result = joinPoint.proceed();
            success = true;
            return result;
        } catch (Throwable throwable) {
            errorMessage = throwable.getMessage();
            throw throwable;
        } finally {
            try {
                auditLogService.record(buildRecord(
                        joinPoint, auditLog, success, errorMessage,
                        System.currentTimeMillis() - startedAt));
            } catch (Exception e) {
                // Auditing must never hide the business result or replace its exception.
                log.warn("Failed to write audit log for {}.{}: {}",
                        joinPoint.getSignature().getDeclaringType().getSimpleName(),
                        joinPoint.getSignature().getName(),
                        e.getMessage());
            }
        }
    }

    private AuditLogRecord buildRecord(ProceedingJoinPoint joinPoint,
                                       AuditLog auditLog,
                                       boolean success,
                                       String errorMessage,
                                       long durationMs) {
        AuditLogRecord record = new AuditLogRecord();
        record.setModule(RequestUtils.truncate(auditLog.module(), 50));
        record.setAction(RequestUtils.truncate(auditLog.action(), 100));
        record.setDescription(auditLog.description().isEmpty()
                ? null : RequestUtils.truncate(auditLog.description(), 200));
        record.setSuccess(success);
        record.setErrorMessage(RequestUtils.truncate(errorMessage, ERROR_MAX_LENGTH));
        record.setDurationMs(durationMs);

        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            HttpServletRequest request = attributes.getRequest();
            record.setUserId((Integer) request.getAttribute("userId"));
            record.setOrgId((Integer) request.getAttribute("orgId"));
            record.setUsername((String) request.getAttribute("username"));
            record.setHttpMethod(RequestUtils.truncate(request.getMethod(), 10));
            record.setRequestUri(RequestUtils.truncate(request.getRequestURI(), 255));
            record.setIp(RequestUtils.clientIp(request));
            record.setUserAgent(RequestUtils.userAgent(request));
        }
        record.setRequestParams(serializeArgs(joinPoint.getArgs()));
        return record;
    }

    private String serializeArgs(Object[] args) {
        if (args == null || args.length == 0) {
            return null;
        }
        List<Object> values = new ArrayList<>();
        for (Object arg : args) {
            if (arg == null
                    || arg instanceof HttpServletRequest
                    || arg instanceof HttpServletResponse
                    || arg instanceof BindingResult
                    || arg instanceof MultipartFile) {
                continue;
            }
            values.add(arg);
        }
        if (values.isEmpty()) {
            return null;
        }
        try {
            String json = objectMapper.writeValueAsString(values.size() == 1 ? values.get(0) : values);
            json = SENSITIVE_JSON.matcher(json).replaceAll("$1\"***\"");
            return RequestUtils.truncate(json, PARAMS_MAX_LENGTH);
        } catch (Exception e) {
            return RequestUtils.truncate(String.valueOf(values), PARAMS_MAX_LENGTH);
        }
    }
}
