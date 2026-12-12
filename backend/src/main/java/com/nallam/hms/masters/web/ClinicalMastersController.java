package com.nallam.hms.masters.web;

import com.nallam.hms.masters.application.ClinicalMastersService;
import com.nallam.hms.masters.application.ClinicalMastersService.BedCategoryInput;
import com.nallam.hms.masters.application.ClinicalMastersService.DoctorInput;
import com.nallam.hms.masters.application.ClinicalMastersService.ServiceInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Doctors, Beds & Tariff (docs/modules/03-masters.md §6): the Super Admin's lists. */
@RestController
@RequestMapping("/api/v1/masters")
class ClinicalMastersController {

  record NewDepartment(
      @NotBlank @Pattern(regexp = "[A-Za-z]{2}", message = "Use two letters, e.g. GM.") String code,
      @NotBlank @Size(max = 80) String name) {}

  record DepartmentChange(@NotBlank @Size(max = 80) String name, boolean active, int version) {}

  record DoctorForm(
      @NotBlank @Size(max = 100) @Pattern(regexp = "(?s).*[A-Za-z].*") String name,
      @NotNull Long departmentId,
      @Size(max = 100) String qualification,
      @Size(max = 40) String registrationNo,
      @Size(max = 20) String room,
      @Size(max = 20) String phone,
      @NotNull BigDecimal feeNew,
      @NotNull BigDecimal feeRevisit,
      @NotNull BigDecimal ipVisitFee,
      @NotEmpty Set<@Min(0) @Max(6) Integer> days,
      @NotNull LocalTime start,
      @NotNull LocalTime end,
      Long userId,
      boolean active,
      int version) {

    DoctorInput input() {
      return new DoctorInput(
          name,
          departmentId,
          qualification,
          registrationNo,
          room,
          phone,
          feeNew,
          feeRevisit,
          ipVisitFee,
          days,
          start,
          end,
          userId,
          active);
    }
  }

  record ServiceForm(
      @NotBlank
          @Size(max = 24)
          @Pattern(regexp = "[A-Za-z0-9-]+", message = "Letters, digits and -.")
          String code,
      @NotBlank @Size(max = 120) String name,
      @NotNull @Pattern(regexp = "INVESTIGATION|PROCEDURE|OT|NURSING_SERVICE|OTHER")
          String category,
      @NotNull @DecimalMin("0") BigDecimal rate,
      @NotNull @Pattern(regexp = "EACH|HOUR|DAY") String unit,
      boolean opAllowed,
      boolean ipAllowed,
      boolean nonPayable,
      boolean active,
      @Size(max = 200) String reason,
      int version) {

    ServiceInput input() {
      return new ServiceInput(
          code, name, category, rate, unit, opAllowed, ipAllowed, nonPayable, active, reason);
    }
  }

  record BedRate(
      @NotBlank String code,
      BigDecimal bedRate,
      BigDecimal nursingRate,
      BigDecimal suggestedAdvance) {}

  record BedRates(@NotNull @Size(max = 10) List<@Valid @NotNull BedRate> categories) {}

  record WardForm(
      @NotBlank @Size(max = 16) @Pattern(regexp = "[A-Za-z0-9-]+") String code,
      @NotBlank @Size(max = 80) String name,
      @NotBlank @Pattern(regexp = "GENERAL|SEMI_PRIVATE|PRIVATE|ICU") String category,
      @Size(max = 40) String floor,
      boolean active,
      int version) {}

  record NewBed(@NotBlank @Size(max = 16) @Pattern(regexp = "[A-Za-z0-9-]+") String code) {}

  record BedState(boolean active) {}

  private final ClinicalMastersService masters;

  ClinicalMastersController(ClinicalMastersService masters) {
    this.masters = masters;
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @GetMapping("/departments")
  List<ClinicalMastersService.DepartmentView> departments() {
    return masters.departments();
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @PostMapping("/departments")
  @ResponseStatus(HttpStatus.CREATED)
  ClinicalMastersService.DepartmentView addDepartment(@Valid @RequestBody NewDepartment body) {
    return masters.addDepartment(body.code(), body.name());
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @PutMapping("/departments/{id}")
  ClinicalMastersService.DepartmentView updateDepartment(
      @PathVariable long id, @Valid @RequestBody DepartmentChange body) {
    return masters.updateDepartment(id, body.version(), body.name(), body.active());
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @GetMapping("/doctors")
  List<ClinicalMastersService.DoctorView> doctors() {
    return masters.doctors();
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @GetMapping("/doctors/logins")
  List<ClinicalMastersService.LoginChoice> doctorLogins() {
    return masters.doctorLogins();
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @PostMapping("/doctors")
  @ResponseStatus(HttpStatus.CREATED)
  ClinicalMastersService.DoctorView addDoctor(@Valid @RequestBody DoctorForm body) {
    return masters.addDoctor(body.input());
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @PutMapping("/doctors/{id}")
  ClinicalMastersService.DoctorView updateDoctor(
      @PathVariable long id, @Valid @RequestBody DoctorForm body) {
    return masters.updateDoctor(id, body.version(), body.input());
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @GetMapping("/tariff")
  List<ClinicalMastersService.ServiceView> services() {
    return masters.services();
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @PostMapping("/tariff")
  @ResponseStatus(HttpStatus.CREATED)
  ClinicalMastersService.ServiceView addService(@Valid @RequestBody ServiceForm body) {
    return masters.addService(body.input());
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @PutMapping("/tariff/{id}")
  ClinicalMastersService.ServiceView updateService(
      @PathVariable long id, @Valid @RequestBody ServiceForm body) {
    return masters.updateService(id, body.version(), body.input());
  }

  /** Any price row (service, fee or bed rate): every rate it has had, newest first. */
  @PreAuthorize("hasAuthority('clinical.masters')")
  @GetMapping("/tariff/{id}/history")
  List<ClinicalMastersService.PriceChange> history(@PathVariable long id) {
    return masters.priceHistory(id);
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @GetMapping("/bed-categories")
  List<ClinicalMastersService.BedCategoryView> bedCategories() {
    return masters.bedCategories();
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @PutMapping("/bed-categories")
  List<ClinicalMastersService.BedCategoryView> saveBedRates(@Valid @RequestBody BedRates body) {
    return masters.saveBedRates(
        body.categories().stream()
            .map(
                r ->
                    new BedCategoryInput(
                        r.code(), r.bedRate(), r.nursingRate(), r.suggestedAdvance()))
            .toList());
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @GetMapping("/wards")
  List<ClinicalMastersService.WardView> wards() {
    return masters.wards();
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @PostMapping("/wards")
  @ResponseStatus(HttpStatus.CREATED)
  ClinicalMastersService.WardView addWard(@Valid @RequestBody WardForm body) {
    return masters.addWard(body.code(), body.name(), body.category(), body.floor());
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @PutMapping("/wards/{id}")
  ClinicalMastersService.WardView updateWard(
      @PathVariable long id, @Valid @RequestBody WardForm body) {
    return masters.updateWard(
        id, body.version(), body.name(), body.category(), body.floor(), body.active());
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @PostMapping("/wards/{id}/beds")
  @ResponseStatus(HttpStatus.CREATED)
  ClinicalMastersService.WardView addBed(@PathVariable long id, @Valid @RequestBody NewBed body) {
    return masters.addBed(id, body.code());
  }

  @PreAuthorize("hasAuthority('clinical.masters')")
  @PutMapping("/beds/{id}")
  ClinicalMastersService.WardView setBed(@PathVariable long id, @RequestBody BedState body) {
    return masters.setBedActive(id, body.active());
  }
}
