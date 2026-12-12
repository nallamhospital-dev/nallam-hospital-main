package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.api.error.CommonError;
import com.nallam.hms.platform.auth.AuthDtos.LoginRequest;
import com.nallam.hms.platform.auth.AuthDtos.LoginResponse;
import com.nallam.hms.platform.auth.AuthDtos.MeResponse;
import com.nallam.hms.platform.auth.AuthDtos.Next;
import com.nallam.hms.platform.auth.AuthDtos.TwoStepRequest;
import com.nallam.hms.platform.config.HmsProperties;
import com.nallam.hms.platform.network.ClientIpResolver;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Sign in, two-step code, sign out, who am I (01-platform §4.1–4.2, §8). */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

  private static final Logger log = LoggerFactory.getLogger(AuthController.class);

  private final SignInService signIn;
  private final SessionManager sessions;
  private final SignInRateLimiter limiter;
  private final ClientIpResolver clientIp;
  private final MeViews me;
  private final String deviceCookie;

  AuthController(
      SignInService signIn,
      SessionManager sessions,
      SignInRateLimiter limiter,
      ClientIpResolver clientIp,
      MeViews me,
      HmsProperties properties) {
    this.signIn = signIn;
    this.sessions = sessions;
    this.limiter = limiter;
    this.clientIp = clientIp;
    this.me = me;
    this.deviceCookie = properties.security().deviceCookieName();
  }

  /** Sets the CSRF cookie the sign-in form must echo; called when the sign-in page opens. */
  @GetMapping("/csrf")
  @PreAuthorize("permitAll()")
  ResponseEntity<Void> csrf(CsrfToken token) {
    token.getToken();
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/login")
  @PreAuthorize("permitAll()")
  LoginResponse login(
      @Valid @RequestBody LoginRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    InetAddress ip = clientIp.resolve(request);
    String account = body.username().trim().toLowerCase(Locale.ROOT);
    if (!limiter.tryAttempt(ip.getHostAddress(), account)) {
      log.warn("Sign-in rate limit hit");
      throw new SignInException(SignInError.TOO_MANY_ATTEMPTS);
    }
    return respond(
        signIn.passwordStep(body.username(), body.password(), ip, deviceSecret(request)),
        request,
        response);
  }

  @PostMapping("/two-step")
  @PreAuthorize("permitAll()")
  LoginResponse twoStep(
      @Valid @RequestBody TwoStepRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    PendingTwoStep pending =
        sessions
            .pendingTwoStep(request)
            .orElseThrow(() -> new SignInException(CommonError.NOT_SIGNED_IN));
    InetAddress ip = clientIp.resolve(request);
    if (!limiter.tryAttempt(ip.getHostAddress(), "two-step:" + pending.userId())) {
      log.warn("Two-step rate limit hit userId={}", pending.userId());
      throw new SignInException(SignInError.TOO_MANY_ATTEMPTS);
    }
    if (isBlank(body.code()) && isBlank(body.recoveryCode())) {
      throw new SignInException(SignInError.TWO_STEP_INVALID);
    }
    return respond(
        signIn.twoStep(pending, body.code(), body.recoveryCode(), ip), request, response);
  }

  @PostMapping("/logout")
  @PreAuthorize("permitAll()")
  ResponseEntity<Void> logout(
      @AuthenticationPrincipal AuthenticatedUser user,
      HttpServletRequest request,
      HttpServletResponse response) {
    if (user != null) {
      signIn.signOut(user, clientIp.resolve(request));
    }
    sessions.signOut(request, response);
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/me")
  @PreAuthorize("isAuthenticated()")
  MeResponse me(@AuthenticationPrincipal AuthenticatedUser user) {
    return me.of(user);
  }

  private LoginResponse respond(
      SignInService.Result result, HttpServletRequest request, HttpServletResponse response) {
    return switch (result) {
      case SignInService.Result.Failed failed ->
          throw new SignInException(failed.error(), failed.args());
      case SignInService.Result.TwoStepDue due -> {
        sessions.startTwoStep(request, due.pending());
        yield new LoginResponse(Next.TWO_STEP, null);
      }
      case SignInService.Result.SignedIn signedIn -> {
        sessions.signIn(request, response, signedIn.user(), signedIn.authorities());
        MeResponse view = me.of(signedIn.user());
        yield new LoginResponse(Next.SIGNED_IN, view);
      }
    };
  }

  private String deviceSecret(HttpServletRequest request) {
    Cookie[] cookies = request.getCookies();
    return cookies == null
        ? null
        : Arrays.stream(cookies)
            .filter(c -> deviceCookie.equals(c.getName()))
            .map(Cookie::getValue)
            .findFirst()
            .orElse(null);
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
