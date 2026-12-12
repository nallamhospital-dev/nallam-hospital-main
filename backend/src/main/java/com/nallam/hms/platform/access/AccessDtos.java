package com.nallam.hms.platform.access;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

/** Request and response bodies of the Roles and User Accounts screens. */
public final class AccessDtos {

  private AccessDtos() {}

  public record Responsibility(String code, String description) {}

  public record ResponsibilityGroup(String name, List<Responsibility> responsibilities) {}

  public record RoleView(
      long id,
      String code,
      String name,
      String description,
      boolean active,
      boolean locked,
      boolean needsTwoStep,
      List<String> responsibilities,
      long activeUsers,
      int version) {}

  public record RoleRequest(
      @NotBlank @Size(max = 60) String name,
      @NotNull @Size(max = 255) String description,
      @NotNull Boolean needsTwoStep,
      @NotEmpty Set<@NotBlank String> responsibilities,
      Integer version) {}

  public record UserView(
      long id,
      String username,
      String fullName,
      String phone,
      String designation,
      String qualification,
      String councilRegNo,
      boolean signatory,
      boolean hasSignature,
      long roleId,
      String roleName,
      String status,
      boolean locked,
      boolean twoStepSetUp,
      boolean mustChangePassword,
      OffsetDateTime lastSignInAt,
      int version) {}

  public record UsersOverview(List<UserView> users, int maxAccounts, long activeAccounts) {}

  public record CreateUserRequest(
      @NotBlank @Pattern(regexp = "^[a-z][a-z0-9._]{2,19}$") String username,
      @NotBlank @Size(max = 100) String fullName,
      @Size(max = 20) String phone,
      @NotNull Long roleId,
      @Size(max = 60) String designation,
      @Size(max = 100) String qualification,
      @Size(max = 40) String councilRegNo,
      boolean signatory,
      @NotBlank @Size(max = 128) String temporaryPassword) {}

  public record UpdateUserRequest(
      @NotBlank @Size(max = 100) String fullName,
      @Size(max = 20) String phone,
      @NotNull Long roleId,
      @Size(max = 60) String designation,
      @Size(max = 100) String qualification,
      @Size(max = 40) String councilRegNo,
      boolean signatory,
      @NotNull Integer version) {}

  public record PasswordResetRequest(@NotBlank @Size(max = 128) String temporaryPassword) {}
}
