package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.config.Deployment;
import com.nallam.hms.platform.user.UiTheme;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** Request and response bodies of /auth and /me (01-platform §8). */
final class AuthDtos {

  private AuthDtos() {}

  // Max lengths stop huge inputs from reaching the (deliberately slow) password hash.
  record LoginRequest(
      @NotBlank @Size(max = 64) String username, @NotBlank @Size(max = 128) String password) {}

  record TwoStepRequest(
      @Pattern(regexp = "\\d{6}") String code, @Size(max = 32) String recoveryCode) {}

  record ChangePasswordRequest(
      @NotBlank @Size(max = 128) String currentPassword,
      @NotBlank @Size(max = 128) String newPassword) {}

  record ConfirmTwoStepRequest(@NotBlank @Pattern(regexp = "\\d{6}") String code) {}

  enum Next {
    TWO_STEP,
    SIGNED_IN
  }

  record LoginResponse(Next next, MeResponse me) {}

  record RoleView(String code, String name) {}

  record PreviousSignIn(OffsetDateTime at, String ip) {}

  record MeResponse(
      long id,
      String username,
      String fullName,
      String designation,
      RoleView role,
      SignInStage stage,
      boolean twoStepEnabled,
      boolean twoStepAvailable,
      List<String> permissions,
      PreviousSignIn previousSignIn,
      LocalDate businessDate,
      OffsetDateTime serverTime,
      int idleMinutes,
      PasswordRules passwordRules,
      Preferences preferences,
      /* STAGING or PRODUCTION, so the screen can label a test system (D-039). */
      Deployment.Environment environment) {}

  /** Screen preferences kept on the account (D-029). */
  record Preferences(UiTheme theme, boolean sidebarCollapsed) {}

  record PreferencesRequest(@NotNull UiTheme theme, @NotNull Boolean sidebarCollapsed) {}

  /** What the change-password screen checks and shows (staging is looser, D-026). */
  record PasswordRules(int minLength, String description) {}

  record TwoStepSwitchRequest(
      @NotNull Boolean on, @NotBlank @Size(max = 128) String currentPassword) {}

  record TwoStepSwitchResponse(boolean available, boolean on) {}

  record TwoStepSetupResponse(String qrImage, String manualKey) {}

  record TwoStepConfirmedResponse(List<String> recoveryCodes, MeResponse me) {}
}
