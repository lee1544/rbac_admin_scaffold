-- ============================================================
-- RBAC Admin Scaffold - schema migration V1 (consolidated baseline)
--
-- Creates every base table in one migration:
--   * organization / user / role / permission and their relations
--   * password-security columns on t_user
--   * login logs and operation audit logs
--
-- Executed automatically by Flyway on application startup.
-- Requires an existing, empty MySQL database, for example:
--   CREATE DATABASE rbac_admin_scaffold DEFAULT CHARACTER SET utf8mb4;
--
-- Seed data (base permissions, default organization, system roles and
-- the default admin account) is inserted idempotently by
-- com.example.rbac.bootstrap.DataInitializer after Flyway finishes.
--
-- This file replaces the former V1 + V2 + V3 chain. Databases created
-- before the consolidation must be rebuilt, or their flyway_schema_history
-- reconciled manually, before upgrading.
-- ============================================================

SET NAMES utf8mb4;

CREATE TABLE t_organization (
    id          INT          NOT NULL AUTO_INCREMENT,
    org_code    VARCHAR(50)  NOT NULL,
    org_name    VARCHAR(100) NOT NULL,
    description VARCHAR(500) NULL,
    status      INT          NOT NULL DEFAULT 1 COMMENT '1=enabled, 0=disabled',
    create_time DATETIME     NULL,
    update_time DATETIME     NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_organization_code (org_code),
    UNIQUE KEY uk_organization_name (org_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '组织';

CREATE TABLE t_user (
    id                   INT          NOT NULL AUTO_INCREMENT,
    username             VARCHAR(50)  NOT NULL,
    password             VARCHAR(100) NOT NULL COMMENT 'BCrypt hash',
    real_name            VARCHAR(50)  NULL,
    org_id               INT          NOT NULL,
    status               INT          NOT NULL DEFAULT 1 COMMENT '1=enabled, 0=disabled',
    last_login_time      DATETIME     NULL,
    must_change_password TINYINT      NOT NULL DEFAULT 0 COMMENT '1=must change initial/reset password',
    token_version        INT          NOT NULL DEFAULT 0 COMMENT 'incremented to revoke existing JWT tokens',
    create_time          DATETIME     NULL,
    update_time          DATETIME     NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_username (username),
    KEY idx_user_org (org_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户';

CREATE TABLE t_role (
    id          INT          NOT NULL AUTO_INCREMENT,
    role_code   VARCHAR(50)  NOT NULL,
    role_name   VARCHAR(50)  NOT NULL,
    description VARCHAR(500) NULL,
    org_id      INT          NULL COMMENT 'NULL = global role',
    status      INT          NOT NULL DEFAULT 1 COMMENT '1=enabled, 0=disabled',
    create_time DATETIME     NULL,
    update_time DATETIME     NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_code_org (role_code, org_id),
    KEY idx_role_org (org_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '角色';

CREATE TABLE t_user_role (
    id      INT NOT NULL AUTO_INCREMENT,
    user_id INT NOT NULL,
    role_id INT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_role (user_id, role_id),
    KEY idx_user_role_role (role_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户-角色关联';

CREATE TABLE t_permission (
    id              INT          NOT NULL AUTO_INCREMENT,
    permission_code VARCHAR(100) NOT NULL,
    permission_name VARCHAR(100) NOT NULL,
    status          INT          NOT NULL DEFAULT 1 COMMENT '1=enabled, 0=disabled',
    create_time     DATETIME     NULL,
    update_time     DATETIME     NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_permission_code (permission_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '权限';

CREATE TABLE t_role_permission (
    id            INT NOT NULL AUTO_INCREMENT,
    role_id       INT NOT NULL,
    permission_id INT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_permission (role_id, permission_id),
    KEY idx_role_permission_permission (permission_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '角色-权限关联';

CREATE TABLE t_login_log (
    id             INT          NOT NULL AUTO_INCREMENT,
    user_id        INT          NULL,
    username       VARCHAR(50)  NOT NULL,
    org_id         INT          NULL,
    ip             VARCHAR(50)  NULL,
    user_agent     VARCHAR(500) NULL,
    success        TINYINT      NOT NULL DEFAULT 1 COMMENT '1=success, 0=failure',
    failure_reason VARCHAR(200) NULL,
    login_time     DATETIME     NOT NULL,
    create_time    DATETIME     NULL,
    update_time    DATETIME     NULL,
    PRIMARY KEY (id),
    KEY idx_login_log_user (user_id),
    KEY idx_login_log_org (org_id),
    KEY idx_login_log_time (login_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '登录日志';

CREATE TABLE t_audit_log (
    id             INT          NOT NULL AUTO_INCREMENT,
    user_id        INT          NULL,
    username       VARCHAR(50)  NULL,
    org_id         INT          NULL,
    module         VARCHAR(50)  NOT NULL,
    action         VARCHAR(100) NOT NULL,
    description    VARCHAR(200) NULL,
    http_method    VARCHAR(10)  NULL,
    request_uri    VARCHAR(255) NULL,
    request_params TEXT         NULL COMMENT 'sensitive password/token fields are masked',
    ip             VARCHAR(50)  NULL,
    user_agent     VARCHAR(500) NULL,
    success        TINYINT      NOT NULL DEFAULT 1 COMMENT '1=success, 0=failure',
    error_message  VARCHAR(500) NULL,
    duration_ms    BIGINT       NOT NULL DEFAULT 0,
    create_time    DATETIME     NULL,
    update_time    DATETIME     NULL,
    PRIMARY KEY (id),
    KEY idx_audit_log_user (user_id),
    KEY idx_audit_log_org (org_id),
    KEY idx_audit_log_module (module),
    KEY idx_audit_log_time (create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '操作审计日志';
