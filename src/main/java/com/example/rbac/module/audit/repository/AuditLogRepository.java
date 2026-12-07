package com.example.rbac.module.audit.repository;

import com.example.rbac.module.audit.entity.AuditLogRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLogRecord, Integer> {

    @Query("select a from AuditLogRecord a where " +
            "(:orgId is null or a.orgId = :orgId) and " +
            "(:module is null or :module = '' or a.module = :module) and " +
            "(:action is null or :action = '' or a.action = :action) and " +
            "(:username is null or :username = '' or a.username like concat('%', concat(:username, '%'))) and " +
            "(:success is null or a.success = :success) " +
            "order by a.id desc")
    Page<AuditLogRecord> search(@Param("orgId") Integer orgId,
                                @Param("module") String module,
                                @Param("action") String action,
                                @Param("username") String username,
                                @Param("success") Boolean success,
                                Pageable pageable);
}
