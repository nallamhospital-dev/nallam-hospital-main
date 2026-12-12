package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.api.security.CurrentUser;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
class SecurityContextCurrentUser implements CurrentUser {

  @Override
  public long id() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser me) {
      return me.userId();
    }
    throw new IllegalStateException("No signed-in user");
  }

  @Override
  public boolean has(String permission) {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null
        && auth.getAuthorities().stream().anyMatch(a -> permission.equals(a.getAuthority()));
  }
}
