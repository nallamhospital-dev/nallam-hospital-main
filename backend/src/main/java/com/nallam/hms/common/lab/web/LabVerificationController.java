package com.nallam.hms.common.lab.web;

import com.nallam.hms.common.lab.application.LabResults;
import com.nallam.hms.common.lab.application.LabVerification;
import com.nallam.hms.common.lab.application.LabVerification.CallRole;
import com.nallam.hms.common.lab.application.LabVerification.Outcome;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Critical calls and verification (docs/modules/07-lab-part2.md §9, slice L2c). */
@RestController
@RequestMapping("/api/v1/lab/results/orders/{itemId}")
class LabVerificationController {

  record CallForm(
      @Size(max = 200) String toName,
      @NotNull CallRole toRole,
      @Size(max = 20) String phone,
      @NotNull Outcome outcome,
      boolean readBack,
      @Size(max = 200) String note) {}

  record VerifyForm(@PositiveOrZero int version) {}

  private final LabVerification verification;

  LabVerificationController(LabVerification verification) {
    this.verification = verification;
  }

  @PostMapping("/critical-calls")
  @PreAuthorize("hasAnyAuthority('lab.work', 'lab.verify')")
  LabResults.Visit call(@PathVariable long itemId, @Valid @RequestBody CallForm b) {
    return verification.logCall(
        itemId,
        new LabVerification.NewCall(
            b.toName(), b.toRole(), b.phone(), b.outcome(), b.readBack(), b.note()));
  }

  /** The signatory rule itself (LR-23) is checked by the service. */
  @PostMapping("/verify")
  @PreAuthorize("hasAuthority('lab.verify')")
  LabResults.Visit verify(@PathVariable long itemId, @Valid @RequestBody VerifyForm b) {
    return verification.verify(itemId, b.version());
  }
}
