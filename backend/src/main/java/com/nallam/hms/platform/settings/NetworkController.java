package com.nallam.hms.platform.settings;

import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.network.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Settings → Hospital Network Access (01-platform §8: `/allowed-networks`, `network.manage`). */
@RestController
@RequestMapping("/api/v1/allowed-networks")
class NetworkController {

  record AddRequest(
      @NotBlank @Size(max = 100) String label, @NotBlank @Size(max = 64) String address) {}

  record SwitchesRequest(
      @NotNull Boolean restrictStaff,
      int restrictStaffVersion,
      @NotNull Boolean ownerAnywhere,
      int ownerAnywhereVersion) {}

  record Overview(
      NetworkAdminService.Switches switches,
      List<NetworkAdminService.AllowedNetwork> networks,
      String yourAddress) {}

  private final NetworkAdminService networks;
  private final ClientIpResolver clientIp;

  NetworkController(NetworkAdminService networks, ClientIpResolver clientIp) {
    this.networks = networks;
    this.clientIp = clientIp;
  }

  /** Includes the caller's own address, so the Owner can add "this connection" without guessing. */
  @GetMapping
  @PreAuthorize("hasAuthority('network.manage')")
  Overview list(HttpServletRequest request) {
    return new Overview(
        networks.switches(), networks.list(), clientIp.resolve(request).getHostAddress());
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('network.manage')")
  NetworkAdminService.AllowedNetwork add(
      @AuthenticationPrincipal AuthenticatedUser me,
      @Valid @RequestBody AddRequest body,
      HttpServletRequest request) {
    return networks.add(me, body.label(), body.address(), clientIp.resolve(request));
  }

  @PostMapping("/{id}/disable")
  @PreAuthorize("hasAuthority('network.manage')")
  NetworkAdminService.AllowedNetwork disable(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      HttpServletRequest request) {
    return networks.setActive(me, id, false, clientIp.resolve(request));
  }

  @PostMapping("/{id}/enable")
  @PreAuthorize("hasAuthority('network.manage')")
  NetworkAdminService.AllowedNetwork enable(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      HttpServletRequest request) {
    return networks.setActive(me, id, true, clientIp.resolve(request));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAuthority('network.manage')")
  void remove(
      @AuthenticationPrincipal AuthenticatedUser me,
      @PathVariable long id,
      HttpServletRequest request) {
    networks.remove(me, id, clientIp.resolve(request));
  }

  @PutMapping("/switches")
  @PreAuthorize("hasAuthority('network.manage')")
  NetworkAdminService.Switches switches(
      @AuthenticationPrincipal AuthenticatedUser me,
      @Valid @RequestBody SwitchesRequest body,
      HttpServletRequest request) {
    List<SettingsService.Change> changes = new ArrayList<>();
    changes.add(
        new SettingsService.Change(
            SettingKey.NETWORK_RESTRICT_STAFF.key(),
            body.restrictStaff().toString(),
            body.restrictStaffVersion()));
    changes.add(
        new SettingsService.Change(
            SettingKey.NETWORK_OWNER_ANYWHERE.key(),
            body.ownerAnywhere().toString(),
            body.ownerAnywhereVersion()));
    return networks.changeSwitches(me, changes, clientIp.resolve(request));
  }
}
