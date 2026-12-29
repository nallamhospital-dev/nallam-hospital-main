package com.nallam.hms.common.lab.web;

import com.nallam.hms.common.lab.application.LabResults;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Receive, reject and results (docs/modules/07-lab-part2.md §9, slice L2b). */
@RestController
@RequestMapping("/api/v1/lab")
class LabResultsController {

  record ScanForm(@NotBlank @Size(max = 24) String code) {}

  record RejectForm(@NotBlank @Size(max = 24) String code, @Size(max = 200) String reason) {}

  record ResultsForm(
      @PositiveOrZero int version,
      @NotNull @Size(max = 60) Map<String, @Size(max = 200) String> values,
      @Size(max = 300) String reason) {}

  record PregnancyForm(Boolean pregnant) {}

  private final LabResults results;

  LabResultsController(LabResults results) {
    this.results = results;
  }

  @PostMapping("/samples/receive")
  @PreAuthorize("hasAuthority('lab.work')")
  LabResults.Visit receive(@Valid @RequestBody ScanForm body) {
    return results.receive(body.code());
  }

  @PostMapping("/samples/reject")
  @PreAuthorize("hasAuthority('lab.work')")
  LabResults.Visit reject(@Valid @RequestBody RejectForm body) {
    return results.reject(body.code(), body.reason());
  }

  @GetMapping("/results/visits/{id}")
  @PreAuthorize("hasAuthority('lab.view')")
  LabResults.Visit visit(@PathVariable long id) {
    return results.visit(id);
  }

  @PutMapping("/results/orders/{itemId}")
  @PreAuthorize("hasAuthority('lab.work')")
  LabResults.Visit save(@PathVariable long itemId, @Valid @RequestBody ResultsForm body) {
    return results.save(itemId, body.version(), body.values(), body.reason());
  }

  @PutMapping("/results/visits/{id}/pregnancy")
  @PreAuthorize("hasAuthority('lab.work')")
  LabResults.Visit pregnancy(@PathVariable long id, @RequestBody PregnancyForm body) {
    return results.pregnancy(id, body.pregnant());
  }
}
