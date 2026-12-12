package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.config.UserIdentity;
import java.io.Serial;
import java.io.Serializable;
import java.security.Principal;
import java.time.Instant;

/**
 * The principal kept in the server session (never sent to the browser as a token). Serializable
 * because Spring Session stores it in SPRING_SESSION_ATTRIBUTES.
 */
public record AuthenticatedUser(
    long userId,
    String username,
    String fullName,
    long roleId,
    String roleCode,
    String roleName,
    SignInStage stage,
    Long workstationId,
    String ip,
    Instant signedInAt,
    Instant previousSignInAt,
    String previousSignInIp)
    implements UserIdentity, Principal, Serializable {

  @Serial private static final long serialVersionUID = 1L;

  /** Session index key; ids, not names, so it never changes for a user. */
  public String sessionPrincipalName() {
    return principalNameOf(userId);
  }

  public static String principalNameOf(long userId) {
    return "user:" + userId;
  }

  /** The same session after the Super Admin renamed or re-ticked the role (R-7). */
  AuthenticatedUser withRoleName(String newRoleName) {
    return new AuthenticatedUser(
        userId,
        username,
        fullName,
        roleId,
        roleCode,
        newRoleName,
        stage,
        workstationId,
        ip,
        signedInAt,
        previousSignInAt,
        previousSignInIp);
  }

  @Override
  public String getName() {
    return sessionPrincipalName();
  }

  AuthenticatedUser withStage(SignInStage newStage) {
    return new AuthenticatedUser(
        userId,
        username,
        fullName,
        roleId,
        roleCode,
        roleName,
        newStage,
        workstationId,
        ip,
        signedInAt,
        previousSignInAt,
        previousSignInIp);
  }
}
