package com.nallam.hms.platform.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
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
 * again after the code (no session fixation), one session per user, a fresh CSRF token after each
 * change of who is signed in.
 */
@Component
public class SessionManager {

  private static final Logger log = LoggerFactory.getLogger(SessionManager.class);
  static final String PENDING_TWO_STEP_SECRET = SessionManager.class.getName() + ".TWO_STEP_SECRET";

  private final FindByIndexNameSessionRepository<? extends Session> sessions;
  private final CsrfTokenRepository csrf;
  private final SignInPolicy policy;
  private final SessionEndings endings;
  private final SecurityContextRepository contexts = new HttpSessionSecurityContextRepository();

  public SessionManager(
      FindByIndexNameSessionRepository<? extends Session> sessions,
      CsrfTokenRepository csrf,
      SignInPolicy policy,
      SessionEndings endings) {
    this.sessions = sessions;
    this.csrf = csrf;
    this.policy = policy;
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

  /** Step 9: signed in. Ends the user's other sessions when one session per user is on (P-6). */
  public void signIn(
      HttpServletRequest request,
      HttpServletResponse response,
      AuthenticatedUser user,
      List<String> authorities) {
    if (policy.singleSession()) {
      endOtherSessions(user, currentSessionId(request), SignInError.SIGNED_IN_ELSEWHERE);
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
