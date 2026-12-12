package com.nallam.hms.platform.user;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RoleRepository extends JpaRepository<Role, Long> {

  Optional<Role> findByCode(String code);

  Optional<Role> findByNameKey(String nameKey);

  @Query(
      value =
          "SELECT p.code FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id"
              + " WHERE rp.role_id = :roleId ORDER BY p.code",
      nativeQuery = true)
  List<String> permissionCodes(Long roleId);
}
