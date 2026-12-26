package com.nallam.hms.masters.web;

import com.nallam.hms.masters.application.LabTests;
import com.nallam.hms.masters.domain.LabTestRules;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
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

/** The Lab Test list (docs/modules/07-lab.md §8); shape and rules are checked in the service. */
@RestController
@RequestMapping("/api/v1/lab/tests")
class LabTestController {

  record RangeForm(
      @Size(max = 40) String label,
      @Size(max = 3) String sex,
      int ageFromDays,
      Integer ageToDays,
      boolean pregnant,
      BigDecimal low,
      BigDecimal high,
      BigDecimal critLow,
      BigDecimal critHigh) {}

  record ParameterForm(
      @Size(max = 80) String name,
      @Size(max = 4) String kind,
      @Size(max = 24) String unit,
      BigDecimal low,
      BigDecimal high,
      BigDecimal critLow,
      BigDecimal critHigh,
      @Size(max = 80) String expected,
      @Size(max = 20) List<@Valid @NotNull RangeForm> ranges) {}

  record TestForm(
      @Size(max = 24) String code,
      @Size(max = 120) String name,
      BigDecimal price,
      @Size(max = 40) String department,
      @Size(max = 40) String sampleType,
      @Size(max = 12) String container,
      int tatHours,
      @Size(max = 120) String method,
      @Size(max = 255) String note,
      boolean rxRequired,
      boolean consentRequired,
      boolean confidential,
      @Size(max = 8) String notifiable,
      @Size(max = 60) List<@Valid @NotNull ParameterForm> parameters) {

    LabTestRules.Test test() {
      return new LabTestRules.Test(
          code,
          name,
          price,
          department,
          sampleType,
          container,
          tatHours,
          method,
          note,
          rxRequired,
          consentRequired,
          confidential,
          notifiable,
          parameters == null
              ? List.of()
              : parameters.stream().map(LabTestController::parameter).toList());
    }
  }

  record ChangeRequest(
      int version, @Size(max = 200) String reason, @NotNull @Valid TestForm test) {}

  record ActiveRequest(int version, @Size(max = 200) String reason) {}

  private final LabTests tests;

  LabTestController(LabTests tests) {
    this.tests = tests;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('labtest.view')")
  List<LabTests.View> list() {
    return tests.list();
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('labtest.view')")
  LabTests.View get(@PathVariable long id) {
    return tests.get(id);
  }

  @GetMapping("/{id}/versions")
  @PreAuthorize("hasAuthority('labtest.view')")
  List<LabTests.VersionView> versions(@PathVariable long id) {
    return tests.versions(id);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('labtest.manage')")
  LabTests.View add(@Valid @RequestBody TestForm body) {
    return tests.add(body.test());
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('labtest.manage')")
  LabTests.View change(@PathVariable long id, @Valid @RequestBody ChangeRequest body) {
    return tests.change(id, body.version(), body.test().test(), body.reason());
  }

  @PostMapping("/{id}/stop")
  @PreAuthorize("hasAuthority('labtest.manage')")
  LabTests.View stop(@PathVariable long id, @Valid @RequestBody ActiveRequest body) {
    return tests.setActive(id, body.version(), false, body.reason());
  }

  @PostMapping("/{id}/restart")
  @PreAuthorize("hasAuthority('labtest.manage')")
  LabTests.View restart(@PathVariable long id, @Valid @RequestBody ActiveRequest body) {
    return tests.setActive(id, body.version(), true, body.reason());
  }

  private static LabTestRules.Parameter parameter(ParameterForm p) {
    return new LabTestRules.Parameter(
        p.name(),
        p.kind(),
        p.unit(),
        p.low(),
        p.high(),
        p.critLow(),
        p.critHigh(),
        p.expected(),
        p.ranges() == null
            ? List.of()
            : p.ranges().stream()
                .map(
                    r ->
                        new LabTestRules.Range(
                            r.label(),
                            r.sex(),
                            r.ageFromDays(),
                            r.ageToDays(),
                            r.pregnant(),
                            r.low(),
                            r.high(),
                            r.critLow(),
                            r.critHigh()))
                .toList());
  }
}
