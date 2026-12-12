package com.nallam.hms.platform.user;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

  Optional<UserAccount> findByUsername(String username);

  /**
   * Row-locked, so parallel wrong attempts on one account each count (no lost increment lets an
   * attacker get past the lockout). Plain FOR UPDATE: Hibernate's "FOR UPDATE OF alias" is refused
   * by TiDB (D-031), and this locks the same single row on MySQL.
   */
  @Query(value = "SELECT * FROM users WHERE username = :username FOR UPDATE", nativeQuery = true)
  Optional<UserAccount> findForUpdateByUsername(String username);

  @Query(value = "SELECT * FROM users WHERE id = :id FOR UPDATE", nativeQuery = true)
  Optional<UserAccount> findForUpdateById(Long id);
}
