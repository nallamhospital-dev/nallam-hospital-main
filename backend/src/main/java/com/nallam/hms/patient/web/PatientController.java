package com.nallam.hms.patient.web;

import com.nallam.hms.patient.application.PatientInput;
import com.nallam.hms.patient.application.PatientService;
import com.nallam.hms.patient.application.PatientView;
import com.nallam.hms.patient.domain.Gender;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Patients (K04 §9). Reception registers; every role with patient.view searches and opens. */
@RestController
@RequestMapping("/api/v1/patients")
class PatientController {

  /** The form; shapes are checked here, the age / date of birth rule in the service. */
  record PatientForm(
      @NotNull @Size(min = 2, max = 100) @Pattern(regexp = ".*\\S.*\\S.*") String fullName,
      @NotNull Gender gender,
      LocalDate dob,
      @Min(0) @Max(120) Integer age,
      @NotNull
          @Pattern(
              regexp = "(\\+91)?[6-9]\\d{9}",
              message = "Enter a valid 10-digit mobile number.")
          String mobile,
      @Pattern(regexp = "(\\d{10})?", message = "Enter a valid 10-digit number.") String altMobile,
      @Email(regexp = "([^\\s@]+@[^\\s@]+\\.[^\\s@]{2,})?") @Size(max = 120) String email,
      @Size(max = 200) String address,
      @Size(max = 60) String city,
      @Pattern(regexp = "(\\d{6})?", message = "Pincode must be 6 digits.") String pincode,
      @Size(max = 100) String guardianName,
      @Pattern(regexp = "(A\\+|A-|B\\+|B-|AB\\+|AB-|O\\+|O-)?") String bloodGroup,
      @Size(max = 200) String allergies,
      Boolean whatsappConsent) {

    PatientInput input() {
      return new PatientInput(
          fullName,
          gender,
          dob,
          age,
          mobile,
          altMobile,
          email,
          address,
          city,
          pincode,
          guardianName,
          bloodGroup,
          allergies,
          whatsappConsent == null || whatsappConsent);
    }
  }

  record RegisterRequest(@NotNull @Valid PatientForm patient, boolean differentPerson) {}

  record UpdateRequest(@NotNull @Valid PatientForm patient, int version) {}

  record DuplicateCheck(
      String fullName,
      String mobile,
      LocalDate dob,
      @Min(0) @Max(120) Integer age,
      Long excludeId) {}

  private final PatientService patients;

  PatientController(PatientService patients) {
    this.patients = patients;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('patient.view')")
  PatientService.Page search(
      @RequestParam(required = false) String q,
      @RequestParam(required = false) @Pattern(regexp = "[MFO]?") String gender,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "registered,desc")
          @Pattern(regexp = "(uhid|name|age|mobile|area|registered),(asc|desc)")
          String sort) {
    return patients.search(q, gender, page, sort);
  }

  @GetMapping("/summary")
  @PreAuthorize("hasAuthority('patient.view')")
  PatientService.Summary summary() {
    return patients.summary();
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('patient.view')")
  PatientView get(@PathVariable long id) {
    return patients.get(id);
  }

  /** A scanned patient card types the Patient ID and Enter (K04 §5). */
  @GetMapping("/by-uhid/{uhid}")
  @PreAuthorize("hasAuthority('patient.view')")
  PatientView byUhid(@PathVariable @Size(max = 16) String uhid) {
    return patients.getByUhid(uhid);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('patient.register')")
  PatientView register(@Valid @RequestBody RegisterRequest body) {
    return patients.register(body.patient().input(), body.differentPerson());
  }

  @PostMapping("/duplicate-check")
  @PreAuthorize("hasAnyAuthority('patient.register', 'patient.edit')")
  List<PatientService.Duplicate> duplicateCheck(@Valid @RequestBody DuplicateCheck body) {
    return patients.duplicates(
        body.fullName(), body.mobile(), body.dob(), body.age(), body.excludeId());
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('patient.edit')")
  PatientView update(@PathVariable long id, @Valid @RequestBody UpdateRequest body) {
    return patients.update(id, body.version(), body.patient().input());
  }
}
