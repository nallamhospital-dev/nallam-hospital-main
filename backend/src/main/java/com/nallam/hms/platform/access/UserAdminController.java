package com.nallam.hms.platform.access;

import com.nallam.hms.platform.access.AccessDtos.CreateUserRequest;
import com.nallam.hms.platform.access.AccessDtos.PasswordResetRequest;
import com.nallam.hms.platform.access.AccessDtos.UpdateUserRequest;
import com.nallam.hms.platform.access.AccessDtos.UserView;
import com.nallam.hms.platform.access.AccessDtos.UsersOverview;
import com.nallam.hms.platform.api.files.FileResponses;
import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.network.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.Map;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** User Accounts (01-platform §4.4, §8). */
@RestController
@RequestMapping("/api/v1/users")
class UserAdminController {

  private final UserAdminService users;
  private final ClientIpResolver clientIp;

  UserAdminController(UserAdminService users, ClientIpResolver clientIp) {
    this.users = users;
    this.clientIp = clientIp;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('users.manage')")
  UsersOverview list() {
    return users.overview();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('users.manage')")
  UserView create(
      @AuthenticationPrincipal AuthenticatedUser me,
      @Valid @RequestBody CreateUserRequest body,
      HttpServletRequest request) {
    return users.create(me, body, clientIp.resolve(request));
  }

  @PatchMapping("/{id}")
  @PreAuthorize("hasAuthority('users.manage')")
  UserView update(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      @Valid @RequestBody UpdateUserRequest body,
      HttpServletRequest request) {
    return users.update(me, id, body, clientIp.resolve(request));
  }

  @PostMapping("/{id}/disable")
  @PreAuthorize("hasAuthority('users.manage')")
  UserView disable(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      HttpServletRequest request) {
    return users.disable(me, id, clientIp.resolve(request));
  }

  @PostMapping("/{id}/enable")
  @PreAuthorize("hasAuthority('users.manage')")
  UserView enable(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      HttpServletRequest request) {
    return users.enable(me, id, clientIp.resolve(request));
  }

  @PostMapping("/{id}/password-reset")
  @PreAuthorize("hasAuthority('users.manage')")
  UserView resetPassword(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      @Valid @RequestBody PasswordResetRequest body,
      HttpServletRequest request) {
    return users.resetPassword(me, id, body.temporaryPassword(), clientIp.resolve(request));
  }

  @PostMapping("/{id}/unlock")
  @PreAuthorize("hasAuthority('users.manage')")
  UserView unlock(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      HttpServletRequest request) {
    return users.unlock(me, id, clientIp.resolve(request));
  }

  @PostMapping("/{id}/two-step-reset")
  @PreAuthorize("hasAuthority('users.manage')")
  UserView resetTwoStep(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      HttpServletRequest request) {
    return users.resetTwoStep(me, id, clientIp.resolve(request));
  }

  @PostMapping("/{id}/end-sessions")
  @PreAuthorize("hasAuthority('users.manage')")
  Map<String, Integer> endSessions(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      HttpServletRequest request) {
    return Map.of("ended", users.endSessions(me, id, clientIp.resolve(request)));
  }

  @PostMapping(path = "/{id}/signature", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @PreAuthorize("hasAuthority('users.manage')")
  UserView uploadSignature(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      @RequestParam("file") MultipartFile file,
      HttpServletRequest request)
      throws IOException {
    return users.setSignature(
        me, id, file.getOriginalFilename(), file.getBytes(), clientIp.resolve(request));
  }

  @DeleteMapping("/{id}/signature")
  @PreAuthorize("hasAuthority('users.manage')")
  UserView removeSignature(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      HttpServletRequest request) {
    return users.removeSignature(me, id, clientIp.resolve(request));
  }

  @GetMapping("/{id}/signature")
  @PreAuthorize("hasAuthority('users.manage')")
  ResponseEntity<Resource> signature(
      @AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
    return FileResponses.sendPrivate(users.signature(me, id));
  }
}
