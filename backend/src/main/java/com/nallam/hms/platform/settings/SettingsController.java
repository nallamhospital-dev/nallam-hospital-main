package com.nallam.hms.platform.settings;

import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.network.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Settings → Hospital (01-platform §3, §8). */
@RestController
@RequestMapping("/api/v1/settings")
class SettingsController {

  record ChangeRequest(
      @NotNull @Size(max = 100) String key, @NotNull @Size(max = 1000) String value, int version) {}

  record ChangesRequest(@NotEmpty @Size(max = 50) List<@Valid ChangeRequest> changes) {}

  private final SettingsService settings;
  private final ClientIpResolver clientIp;

  SettingsController(SettingsService settings, ClientIpResolver clientIp) {
    this.settings = settings;
    this.clientIp = clientIp;
  }

  /** The hospital's name and sign-in banner, needed before anyone has signed in. */
  @GetMapping("/branding")
  @PreAuthorize("permitAll()")
  Map<String, String> branding() {
    return settings.branding();
  }

  @GetMapping("/hospital")
  @PreAuthorize("hasAuthority('settings.manage')")
  List<SettingsService.Value> hospital() {
    return List.copyOf(settings.section(SettingKey.Section.HOSPITAL).values());
  }

  @PatchMapping("/hospital")
  @PreAuthorize("hasAuthority('settings.manage')")
  List<SettingsService.Value> changeHospital(
      @AuthenticationPrincipal AuthenticatedUser me,
      @Valid @RequestBody ChangesRequest body,
      HttpServletRequest request) {
    change(me, SettingKey.Section.HOSPITAL, body, request);
    return hospital();
  }

  /** The lab's signing, critical call, hand-over and reporting rules (07-lab-part2 §16). */
  @GetMapping("/lab")
  @PreAuthorize("hasAuthority('settings.manage')")
  List<SettingsService.Value> lab() {
    return List.copyOf(settings.section(SettingKey.Section.LAB).values());
  }

  @PatchMapping("/lab")
  @PreAuthorize("hasAuthority('settings.manage')")
  List<SettingsService.Value> changeLab(
      @AuthenticationPrincipal AuthenticatedUser me,
      @Valid @RequestBody ChangesRequest body,
      HttpServletRequest request) {
    change(me, SettingKey.Section.LAB, body, request);
    return lab();
  }

  private void change(
      AuthenticatedUser me,
      SettingKey.Section section,
      ChangesRequest body,
      HttpServletRequest request) {
    settings.change(
        me,
        section,
        body.changes().stream()
            .map(c -> new SettingsService.Change(c.key(), c.value(), c.version()))
            .toList(),
        clientIp.resolve(request));
  }
}
