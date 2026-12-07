package com.example.rbac.common.util;

import org.springframework.util.StringUtils;

import javax.servlet.http.HttpServletRequest;

/**
 * Request metadata helpers shared by login logging and the audit aspect.
 */
public final class RequestUtils {

    private static final int IP_MAX_LENGTH = 50;
    private static final int USER_AGENT_MAX_LENGTH = 500;

    private RequestUtils() {
    }

    /**
     * Resolves the client address behind the usual reverse-proxy headers.
     */
    public static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwarded)) {
            String first = forwarded.split(",")[0].trim();
            if (StringUtils.hasText(first)) {
                return truncate(first, IP_MAX_LENGTH);
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(realIp)) {
            return truncate(realIp.trim(), IP_MAX_LENGTH);
        }
        return truncate(request.getRemoteAddr(), IP_MAX_LENGTH);
    }

    public static String userAgent(HttpServletRequest request) {
        return request == null ? null : truncate(request.getHeader("User-Agent"), USER_AGENT_MAX_LENGTH);
    }

    public static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
