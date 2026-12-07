package com.example.rbac.module.auth.repository;

import com.example.rbac.module.auth.entity.LoginLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface LoginLogRepository extends JpaRepository<LoginLog, Integer> {

    @Query("select l from LoginLog l where " +
            "(:orgId is null or l.orgId = :orgId) and " +
            "(:username is null or :username = '' or l.username like concat('%', concat(:username, '%'))) and " +
            "(:success is null or l.success = :success) " +
            "order by l.id desc")
    Page<LoginLog> search(@Param("orgId") Integer orgId,
                          @Param("username") String username,
                          @Param("success") Boolean success,
                          Pageable pageable);
}
