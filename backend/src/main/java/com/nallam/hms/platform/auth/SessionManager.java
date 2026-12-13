package com.nallam.hms.platform.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;

/**
 * The server session around sign-in (docs/ai/07, D-022): a new session id after the password and
 * again after the code (no session fixation), at most the Owner's number of sessions per user
 * (D-046), a fresh CSRF token after each change of who is signed in.
 */
@Component
public class SessionManager {

  private static final Logger log = LoggerFactory.getLogger(SessionManager.class);
  static final String PENDING_TWO_STEP_SECRET = SessionManager.class.getName() + ".TWO_STEP_SECRET";

  private final FindByIndexNameSessionRepository<? extends Session> sessions;
  private final CsrfTokenRepository csrf;
  private final SignInPolicy policy;
  private final SessionLimit limit;
  private final SessionEndings endings;
  private final SecurityContextRepository contexts = new HttpSessionSecurityContextRepository();

  public SessionManager(
      FindByIndexNameSessionRepository<? extends Session> sessions,
      CsrfTokenRepository csrf,
      SignInPolicy policy,
      SessionLimit limit,
      SessionEndings endings) {
    this.sessions = sessions;
    this.csrf = csrf;
    this.policy = policy;
    this.limit = limit;
    this.endings = endings;
  }

  /** Password accepted, code due: a fresh session that holds only the pending step. */
  public void startTwoStep(HttpServletRequest request, PendingTwoStep pending) {
    HttpSession session = freshSession(request);
    session.setMaxInactiveInterval((int) SignInService.TWO_STEP_WINDOW.toSeconds());
    session.setAttribute(PendingTwoStep.SESSION_KEY, pending);
  }

  public Optional<PendingTwoStep> pendingTwoStep(HttpServletRequest request) {
    HttpSession session = request.getSession(false);
    return session != null
            && session.getAttribute(PendingTwoStep.SESSION_KEY) instanceof PendingTwoStep pending
        ? Optional.of(pending)
        : Optional.empty();
  }

  /**
   * Step 9: signed in. When the user is already at the limit (P-6, D-046), the oldest sessions end
   * so this one fits.
   */
  public void signIn(
      HttpServletRequest request,
      HttpServletResponse response,
      AuthenticatedUser user,
      List<String> authorities) {
    int perUser = limit.perUser();
    if (perUser != SessionLimit.NO_LIMIT) {
      endOldestSessions(user, currentSessionId(request), perUser);
    }
    HttpSession session = freshSession(request);
    session.removeAttribute(PendingTwoStep.SESSION_KEY);
    session.setMaxInactiveInterval((int) policy.idleTimeout().toSeconds());
    store(request, response, session, user, authorities);
    rotateCsrf(request, response);
  }

  /**
   * After a password change or two-step set-up: new session id, new rights for the new stage, and
   * every other session of the user ended (01-platform §4.2).
   */
  public void refresh(
      HttpServletRequest request,
      HttpServletResponse response,
      AuthenticatedUser user,
      List<String> authorities) {
    endOtherSessions(user, currentSessionId(request), SignInError.ACCOUNT_CHANGED_ELSEWHERE);
    HttpSession session = freshSession(request);
    session.removeAttribute(PENDING_TWO_STEP_SECRET);
    store(request, response, session, user, authorities);
    rotateCsrf(request, response);
  }

  public void signOut(HttpServletRequest request, HttpServletResponse response) {
    HttpSession session = request.getSession(false);
    if (session != null) {
      session.invalidate();
    }
    SecurityContextHolder.clearContext();
    csrf.saveToken(null, request, response);
  }

  public void keepTwoStepSecret(HttpServletRequest request, byte[] encryptedSecret) {
    HttpSession session = request.getSession(false);
    if (session == null) {
      throw new IllegalStateException("Two-step set-up without a session");
    }
    session.setAttribute(PENDING_TWO_STEP_SECRET, encryptedSecret);
  }

  public byte[] pendingTwoStepSecret(HttpServletRequest request) {
    HttpSession session = request.getSession(false);
    return session != null && session.getAttribute(PENDING_TWO_STEP_SECRET) instanceof byte[] s
        ? s.clone()
        : null;
  }

  /**
   * Ends every session of the user except {@code keepSessionId}, noting why; returns how many
   * ended. Call it before the session id changes: the store still knows the current session by its
   * old id.
   */
  int endOtherSessions(AuthenticatedUser user, String keepSessionId, SignInError reason) {
    int ended = 0;
    for (String id : sessions.findByPrincipalName(user.sessionPrincipalName()).keySet()) {
      if (!id.equals(keepSessionId)) {
        endings.record(id, reason);
        sessions.deleteById(id);
        ended++;
      }
    }
    if (ended > 0) {
      log.info("Ended other sessions userId={} count={}", user.userId(), ended);
    }
    return ended;
  }

  private void endOldestSessions(AuthenticatedUser user, String keepSessionId, int perUser) {
    List<String> toEnd =
        oldestToEnd(
            sessions.findByPrincipalName(user.sessionPrincipalName()).values(),
            keepSessionId,
            perUser);
    for (String id : toEnd) {
      endings.record(id, SignInError.SIGNED_IN_ELSEWHERE);
      sessions.deleteById(id);
    }
    if (!toEnd.isEmpty()) {
      log.info("Ended oldest sessions userId={} count={}", user.userId(), toEnd.size());
    }
  }

  /**
   * The sessions to end so that a new one fits under {@code perUser}: the oldest first. The
   * signing-in browser's own session is replaced, not counted; expired ones no longer count.
   */
  static List<String> oldestToEnd(
      Collection<? extends Session> open, String keepSessionId, int perUser) {
    List<? extends Session> others =
        open.stream()
            .filter(s -> !s.getId().equals(keepSessionId) && !s.isExpired())
            .sorted(Comparator.comparing(Session::getCreationTime).thenComparing(Session::getId))
            .toList();
    int over = others.size() - (perUser - 1);
    return over <= 0 ? List.of() : others.subList(0, over).stream().map(Session::getId).toList();
  }

  /** Ends every session of a user (account disabled, role or password changed by an admin). */
  public int endAllSessions(long userId) {
    int ended = 0;
    for (String id :
        sessions.findByPrincipalName(AuthenticatedUser.principalNameOf(userId)).keySet()) {
      endings.record(id, SignInError.SESSION_ENDED_BY_ADMIN);
      sessions.deleteById(id);
      ended++;
    }
    if (ended > 0) {
      log.info("Ended all sessions userId={} count={}", userId, ended);
    }
    return ended;
  }

  private void store(
      HttpServletRequest request,
      HttpServletResponse response,
      HttpSession session,
      AuthenticatedUser user,
      List<String> authorities) {
    session.setAttribute(
        FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, user.sessionPrincipalName());
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(
        UsernamePasswordAuthenticationToken.authenticated(
            user, null, authorities.stream().map(SimpleGrantedAuthority::new).toList()));
    SecurityContextHolder.setContext(context);
    contexts.saveContext(context, request, response);
  }

  private static String currentSessionId(HttpServletRequest request) {
    HttpSession session = request.getSession(false);
    return session == null ? null : session.getId();
  }

  private static HttpSession freshSession(HttpServletRequest request) {
    request.getSession(true);
    request.changeSessionId();
    return request.getSession(false);
  }

  private void rotateCsrf(HttpServletRequest request, HttpServletResponse response) {
    csrf.saveToken(csrf.generateToken(request), request, response);
  }
}
