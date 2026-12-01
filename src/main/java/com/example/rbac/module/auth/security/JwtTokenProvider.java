package com.example.rbac.module.auth.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@Component
public class JwtTokenProvider {

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.expiration:604800}")
    private Long expiration;

    public String generateToken(String username, Integer userId, Integer orgId, int tokenVersion) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", userId);
        claims.put("orgId", orgId);
        claims.put("tokenVersion", tokenVersion);
        Date now = new Date();
        Date expiresAt = new Date(now.getTime() + expiration * 1000);
        return Jwts.builder()
                .setClaims(claims)
                .setSubject(username)
                .setIssuedAt(now)
                .setExpiration(expiresAt)
                .signWith(SignatureAlgorithm.HS512, secretBytes())
                .compact();
    }

    public String getUsername(String token) {
        return parseClaims(token).getSubject();
    }

    public Integer getUserId(String token) {
        return numberClaim(token, "userId");
    }

    public Integer getOrgId(String token) {
        return numberClaim(token, "orgId");
    }

    public Integer getTokenVersion(String token) {
        return numberClaim(token, "tokenVersion");
    }

    /**
     * Verifies the signature and expiry and returns every claim the filter needs in a
     * single parse. Returns null for invalid, expired or incomplete tokens.
     */
    public TokenPayload parseToken(String token) {
        try {
            Claims claims = parseClaims(token);
            Date expiration = claims.getExpiration();
            if (expiration == null || !expiration.after(new Date())) {
                return null;
            }
            String username = claims.getSubject();
            Integer userId = intClaim(claims, "userId");
            if (username == null || userId == null) {
                return null;
            }
            return new TokenPayload(username, userId, intClaim(claims, "orgId"),
                    intClaim(claims, "tokenVersion"));
        } catch (Exception e) {
            return null;
        }
    }

    public boolean validateToken(String token) {
        return parseToken(token) != null;
    }

    public long getExpirationSeconds() {
        return expiration;
    }

    private Integer numberClaim(String token, String name) {
        return intClaim(parseClaims(token), name);
    }

    private Integer intClaim(Claims claims, String name) {
        Object value = claims.get(name);
        return value instanceof Number ? ((Number) value).intValue() : null;
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .setSigningKey(secretBytes())
                .parseClaimsJws(token)
                .getBody();
    }

    private byte[] secretBytes() {
        return secret.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Decoded JWT claims used for authentication, produced by a single parse.
     */
    public static class TokenPayload {

        private final String username;
        private final Integer userId;
        private final Integer orgId;
        private final Integer tokenVersion;

        public TokenPayload(String username, Integer userId, Integer orgId, Integer tokenVersion) {
            this.username = username;
            this.userId = userId;
            this.orgId = orgId;
            this.tokenVersion = tokenVersion;
        }

        public String getUsername() {
            return username;
        }

        public Integer getUserId() {
            return userId;
        }

        public Integer getOrgId() {
            return orgId;
        }

        public Integer getTokenVersion() {
            return tokenVersion;
        }
    }
}
