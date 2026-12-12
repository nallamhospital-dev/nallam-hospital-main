package com.nallam.hms.platform.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * R-7: a full session follows its role. Each request compares the role's version with the one the
 * session last saw; when the Super Admin has changed the role, the session's responsibilities are
 * read again, so the change counts from the next click without a new sign-in. A session whose
 * account was switched off or moved to another role ends here (those actions also end it at once).
 */
public class RoleChangeFilter extends OncePerRequestFilter {

  static final String ROLE_VERSION = RoleChangeFilter.class.getName() + ".ROLE_VERSION";
  private static final Logger log = LoggerFactory.getLogger(RoleChangeFilter.class);

  private final JdbcClient jdbc;
  private final SessionEndings endings;

  public RoleChangeFilter(JdbcClient jdbc, SessionEndings endings) {
    this.jdbc = jdbc;
    this.endings = endings;
  }

  private record Current(String status, long roleId, String roleName, int roleVersion) {}

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    HttpSession session = request.getSession(false);
    if (jdbc != null
        && session != null
        && auth != null
        && auth.getPrincipal() instanceof AuthenticatedUser user
        && user.stage() == SignInStage.FULL) {
      Optional<Current> current = current(user.userId());
      if (current.isEmpty()
          || "DISABLED".equals(current.get().status())
          || current.get().roleId() != user.roleId()) {
        log.info("Session ended: account or role changed userId={}", user.userId());
        if (endings != null) {
          endings.record(session.getId(), SignInError.SESSION_ENDED_BY_ADMIN);
        }
        session.invalidate();
        SecurityContextHolder.clearContext();
      } else if (!Integer.valueOf(current.get().roleVersion())
          .equals(session.getAttribute(ROLE_VERSION))) {
        reload(session, user, current.get());
      }
    }
    chain.doFilter(request, response);
  }

  private Optional<Current> current(long userId) {
    return jdbc.sql(
            "SELECT u.status, u.role_id, r.name, r.version FROM users u"
                + " JOIN roles r ON r.id = u.role_id WHERE u.id = :id")
        .param("id", userId)
        .query(
            (rs, row) ->
                new Current(
                    rs.getString("status"),
                    rs.getLong("role_id"),
                    rs.getString("name"),
                    rs.getInt("version")))
        .optional();
  }

  private void reload(HttpSession session, AuthenticatedUser user, Current current) {
    List<String> codes =
        jdbc.sql(
                "SELECT p.code FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id"
                    + " WHERE rp.role_id = :role")
            .param("role", current.roleId())
            .query(String.class)
            .list();
    List<SimpleGrantedAuthority> authorities = new ArrayList<>();
    codes.forEach(code -> authorities.add(new SimpleGrantedAuthority(code)));
    authorities.add(new SimpleGrantedAuthority(SignInService.FULL_SESSION_AUTHORITY));
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(
        UsernamePasswordAuthenticationToken.authenticated(
            user.withRoleName(current.roleName()), null, authorities));
    SecurityContextHolder.setContext(context);
    session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
    session.setAttribute(ROLE_VERSION, current.roleVersion());
  }
}
