package com.example.rbac.module.permission.repository;

import com.example.rbac.module.permission.entity.Permission;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PermissionRepository extends JpaRepository<Permission, Integer> {

    Optional<Permission> findByPermissionCode(String permissionCode);

    boolean existsByPermissionCode(String permissionCode);

    List<Permission> findByStatus(Integer status);

    /**
     * All permissions assigned to the roles, regardless of role/permission status.
     * Used by the management UI so disabled relations can still be inspected.
     */
    @Query("select distinct p from Permission p, RolePermission rp " +
            "where p.id = rp.permissionId and rp.roleId in :roleIds order by p.id")
    List<Permission> findByRoleIds(@Param("roleIds") Collection<Integer> roleIds);

    /**
     * Effective permissions: only enabled roles and enabled permissions grant access.
     */
    @Query("select distinct p from Permission p, RolePermission rp, Role r " +
            "where p.id = rp.permissionId and rp.roleId = r.id " +
            "and r.id in :roleIds and r.status = 1 and p.status = 1 order by p.id")
    List<Permission> findActiveByRoleIds(@Param("roleIds") Collection<Integer> roleIds);

    @Query("select p from Permission p where " +
            "(:keyword is null or :keyword = '' or p.permissionCode like concat('%', concat(:keyword, '%')) " +
            "or p.permissionName like concat('%', concat(:keyword, '%'))) and " +
            "(:code is null or :code = '' or p.permissionCode like concat('%', concat(:code, '%'))) and " +
            "(:name is null or :name = '' or p.permissionName like concat('%', concat(:name, '%'))) and " +
            "(:status is null or p.status = :status) order by p.id")
    Page<Permission> search(@Param("keyword") String keyword,
                            @Param("code") String code,
                            @Param("name") String name,
                            @Param("status") Integer status,
                            Pageable pageable);
}
