package com.nallam.hms.platform.access;

import com.nallam.hms.platform.access.AccessDtos.ResponsibilityGroup;
import com.nallam.hms.platform.access.AccessDtos.RoleRequest;
import com.nallam.hms.platform.access.AccessDtos.RoleView;
import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.network.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Roles and the responsibility list (01-platform §19). */
@RestController
@RequestMapping("/api/v1")
class RoleController {

  private final RoleAdminService roles;
  private final ClientIpResolver clientIp;

  RoleController(RoleAdminService roles, ClientIpResolver clientIp) {
    this.roles = roles;
    this.clientIp = clientIp;
  }

  @GetMapping("/responsibilities")
  @PreAuthorize("hasAuthority('roles.manage')")
  List<ResponsibilityGroup> responsibilities() {
    return roles.catalogue();
  }

  /** Read by the user form's role picker too, so either permission opens it. */
  @GetMapping("/roles")
  @PreAuthorize("hasAnyAuthority('users.manage', 'roles.manage')")
  List<RoleView> list() {
    return roles.list();
  }

  @PostMapping("/roles")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('roles.manage')")
  RoleView create(
      @AuthenticationPrincipal AuthenticatedUser me,
      @Valid @RequestBody RoleRequest body,
      HttpServletRequest request) {
    return roles.create(me, body, clientIp.resolve(request));
  }

  @PutMapping("/roles/{id}")
  @PreAuthorize("hasAuthority('roles.manage')")
  RoleView update(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      @Valid @RequestBody RoleRequest body,
      HttpServletRequest request) {
    return roles.update(me, id, body, clientIp.resolve(request));
  }

  @PostMapping("/roles/{id}/disable")
  @PreAuthorize("hasAuthority('roles.manage')")
  RoleView disable(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      @RequestParam int version,
      HttpServletRequest request) {
    return roles.setActive(me, id, false, version, clientIp.resolve(request));
  }

  @PostMapping("/roles/{id}/enable")
  @PreAuthorize("hasAuthority('roles.manage')")
  RoleView enable(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      @RequestParam int version,
      HttpServletRequest request) {
    return roles.setActive(me, id, true, version, clientIp.resolve(request));
  }
}
