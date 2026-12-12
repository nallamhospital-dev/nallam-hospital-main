package com.nallam.hms.platform.settings;

import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.config.HmsProperties;
import com.nallam.hms.platform.network.ClientIpResolver;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.Arrays;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Settings → Workstations (01-platform §8: `/workstations`, `network.manage`). */
@RestController
@RequestMapping("/api/v1/workstations")
class WorkstationController {

  record RegisterRequest(
      @NotBlank @Size(max = 100) String name,
      @Size(max = 100) String location,
      @NotEmpty Set<@NotNull Long> roleIds) {}

  record EnforceRequest(@NotNull Boolean enforce, int version) {}

  /** Long-lived: the counter computer keeps it until the Owner revokes the workstation. */
  private static final Duration COOKIE_LIFE = Duration.ofDays(3650);

  private final WorkstationAdminService workstations;
  private final ClientIpResolver clientIp;
  private final String cookieName;
  private final boolean secureCookies;

  WorkstationController(
      WorkstationAdminService workstations,
      ClientIpResolver clientIp,
      HmsProperties properties,
      @Value("${server.servlet.session.cookie.secure:true}") boolean secureCookies) {
    this.workstations = workstations;
    this.clientIp = clientIp;
    this.cookieName = properties.security().deviceCookieName();
    this.secureCookies = secureCookies;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('network.manage')")
  WorkstationAdminService.Overview list(HttpServletRequest request) {
    return workstations.overview(deviceSecret(request));
  }

  /** Must be done on the counter computer itself: the cookie lands in this browser. */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('network.manage')")
  WorkstationAdminService.Workstation register(
      @AuthenticationPrincipal AuthenticatedUser me,
      @Valid @RequestBody RegisterRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    WorkstationAdminService.Registered made =
        workstations.register(
            me,
            body.name(),
            body.location(),
            body.roleIds(),
            deviceSecret(request),
            clientIp.resolve(request));
    ResponseCookie cookie =
        ResponseCookie.from(cookieName, made.deviceSecret())
            .httpOnly(true)
            .secure(secureCookies)
            .sameSite("Strict")
            .path("/")
            .maxAge(COOKIE_LIFE)
            .build();
    response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    return made.workstation();
  }

  @PostMapping("/{id}/revoke")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAuthority('network.manage')")
  void revoke(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      HttpServletRequest request) {
    workstations.revoke(me, id, clientIp.resolve(request));
  }

  @PutMapping("/enforce")
  @PreAuthorize("hasAuthority('network.manage')")
  WorkstationAdminService.Overview enforce(
      @AuthenticationPrincipal AuthenticatedUser me,
      @Valid @RequestBody EnforceRequest body,
      HttpServletRequest request) {
    return workstations.setEnforce(
        me, body.enforce(), body.version(), deviceSecret(request), clientIp.resolve(request));
  }

  private String deviceSecret(HttpServletRequest request) {
    Cookie[] cookies = request.getCookies();
    return cookies == null
        ? null
        : Arrays.stream(cookies)
            .filter(c -> cookieName.equals(c.getName()))
            .map(Cookie::getValue)
            .findFirst()
            .orElse(null);
  }
}
