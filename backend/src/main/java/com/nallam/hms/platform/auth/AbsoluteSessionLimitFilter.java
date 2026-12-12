package com.nallam.hms.platform.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * P-5: a session ends 12 hours after sign-in even if it is used all the time, and after the idle
 * limit without a real action. Requests the screen makes by itself (the bell's live line and its
 * checks, marked {@value #BACKGROUND_HEADER}) do not count as activity, so an open but unattended
 * screen is still signed out. Runs inside the security chain, after the session is loaded.
 */
public class AbsoluteSessionLimitFilter extends OncePerRequestFilter {

  public static final String BACKGROUND_HEADER = "X-HMS-Background";
  static final String LAST_ACTIVE = "HMS_LAST_ACTIVE";
  private static final String LIVE_STREAM = "/api/v1/events/stream";

  private final Clock clock;
  private final SignInPolicy policy;
  private final HandlerExceptionResolver errors;

  public AbsoluteSessionLimitFilter(
      Clock clock, SignInPolicy policy, HandlerExceptionResolver errors) {
    this.clock = clock;
    this.policy = policy;
    this.errors = errors;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    HttpSession session = request.getSession(false);
    if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user && session != null) {
      long now = clock.millis();
      Object stored = session.getAttribute(LAST_ACTIVE);
      long lastActive = stored instanceof Long millis ? millis : user.signedInAt().toEpochMilli();
      boolean tooOld = clock.instant().isAfter(user.signedInAt().plus(policy.absoluteTimeout()));
      boolean idle = now - lastActive > policy.idleTimeout().toMillis();
      if (tooOld || idle) {
        session.invalidate();
        SecurityContextHolder.clearContext();
        errors.resolveException(
            request, response, null, new SignInException(SignInError.SESSION_EXPIRED));
        return;
      }
      if (!isBackground(request)) {
        session.setAttribute(LAST_ACTIVE, now);
      }
    }
    chain.doFilter(request, response);
  }

  private static boolean isBackground(HttpServletRequest request) {
    return request.getHeader(BACKGROUND_HEADER) != null
        || LIVE_STREAM.equals(request.getRequestURI());
  }
}
