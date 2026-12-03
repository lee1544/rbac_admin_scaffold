package com.example.rbac.module.role.listener;

import com.example.rbac.common.event.RolePermissionsChangedEvent;
import com.example.rbac.common.security.UserPermissionCache;
import com.example.rbac.module.role.repository.UserRoleRepository;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

@Component
public class RolePermissionsCacheEvictListener {

    private final UserRoleRepository userRoleRepository;
    private final UserPermissionCache userPermissionCache;

    public RolePermissionsCacheEvictListener(UserRoleRepository userRoleRepository,
                                              UserPermissionCache userPermissionCache) {
        this.userRoleRepository = userRoleRepository;
        this.userPermissionCache = userPermissionCache;
    }

    @EventListener
    public void onRolePermissionsChanged(RolePermissionsChangedEvent event) {
        // Snapshot the members while the old relations are still visible: deleting a
        // role removes its user_role rows in the same transaction, so looking them up
        // after commit would miss exactly the users whose cache must be evicted.
        List<Integer> userIds = userRoleRepository.findUserIdsByRoleId(event.getRoleId());

        // The eviction itself is deferred until after commit, otherwise a concurrent
        // request could reload the pre-change permissions and cache them for an hour.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    userIds.forEach(userPermissionCache::evict);
                }
            });
        } else {
            userIds.forEach(userPermissionCache::evict);
        }
    }
}
