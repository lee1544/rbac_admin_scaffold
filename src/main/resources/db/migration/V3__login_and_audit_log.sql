-- ============================================================
-- Login security and operation audit logs.
--
-- t_login_log: one row per authentication attempt (success or failure).
-- t_audit_log: one row per operation annotated with @AuditLog.
--
-- Host applications may ship these rows to an external log store later.
-- ============================================================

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
