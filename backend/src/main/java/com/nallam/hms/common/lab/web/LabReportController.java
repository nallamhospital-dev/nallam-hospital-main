package com.nallam.hms.common.lab.web;

import com.nallam.hms.common.lab.application.LabMessages;
import com.nallam.hms.common.lab.application.LabRegister;
import com.nallam.hms.common.lab.application.LabReports;
import com.nallam.hms.common.lab.application.LabReports.HandTo;
import com.nallam.hms.common.lab.application.LabResults;
import com.nallam.hms.platform.api.files.FileResponses;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Reports, the report desk and the notifiable register (docs/modules/07-lab-part2.md §9, L2d). */
@RestController
@RequestMapping("/api/v1/lab")
class LabReportController {

  record AmendForm(
      @PositiveOrZero int version,
      @NotNull @Size(max = 60) Map<String, @Size(max = 200) String> values,
      @Size(max = 300) String reason) {}

  record HandOverForm(
      @NotNull HandTo to, @Size(max = 120) String name, boolean counselled, boolean authorised) {}

  record MessageForm(
      @NotNull LabMessages.Kind kind,
      @Size(max = 120) String toName,
      @Size(max = 20) String mobile) {}

  record ReportedForm(@Size(max = 60) String portalRef, @Size(max = 200) String note) {}

  private final LabReports reports;
  private final LabRegister register;
  private final LabMessages messages;

  LabReportController(LabReports reports, LabRegister register, LabMessages messages) {
    this.reports = reports;
    this.register = register;
    this.messages = messages;
  }

  @GetMapping("/reports")
  @PreAuthorize("hasAuthority('lab.deliver')")
  List<LabReports.DeskLine> desk() {
    return reports.desk();
  }

  @GetMapping("/reports/visits/{id}")
  @PreAuthorize("hasAuthority('lab.view')")
  LabReports.Report report(
      @PathVariable long id, @RequestParam(required = false) LocalDateTime asOf) {
    return reports.report(id, asOf);
  }

  @PostMapping("/reports/visits/{id}/printed")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAuthority('lab.view')")
  void printed(@PathVariable long id) {
    reports.printed(id);
  }

  @PostMapping("/reports/visits/{id}/handover")
  @PreAuthorize("hasAuthority('lab.deliver')")
  LabResults.Visit handOver(@PathVariable long id, @Valid @RequestBody HandOverForm b) {
    return reports.handOver(
        id, new LabReports.HandOver(b.to(), b.name(), b.counselled(), b.authorised()));
  }

  @GetMapping("/reports/visits/{id}/doctor-contact")
  @PreAuthorize("hasAuthority('lab.deliver')")
  LabMessages.DoctorContact doctorContact(@PathVariable long id) {
    return messages.doctor(id);
  }

  /** Checks and logs the message, then gives the link the browser opens in WhatsApp. */
  @PostMapping("/reports/visits/{id}/whatsapp")
  @PreAuthorize("hasAuthority('lab.deliver')")
  LabMessages.Sent whatsapp(@PathVariable long id, @Valid @RequestBody MessageForm b) {
    return messages.send(id, new LabMessages.Ask(b.kind(), b.toName(), b.mobile()));
  }

  @GetMapping("/reports/orders/{itemId}/signature")
  @PreAuthorize("hasAuthority('lab.view')")
  ResponseEntity<Resource> signature(@PathVariable long itemId) {
    return FileResponses.sendPrivate(reports.signature(itemId));
  }

  @PostMapping("/results/orders/{itemId}/amendments")
  @PreAuthorize("hasAuthority('lab.verify')")
  LabResults.Visit amend(@PathVariable long itemId, @Valid @RequestBody AmendForm b) {
    return reports.amend(itemId, b.version(), b.values(), b.reason());
  }

  /** Names a patient's disease, so lab staff only. */
  @GetMapping("/notifiables")
  @PreAuthorize("hasAnyAuthority('lab.work', 'lab.verify')")
  List<LabRegister.Case> notifiables() {
    return register.cases();
  }

  @PostMapping("/notifiables/{itemId}/reported")
  @PreAuthorize("hasAnyAuthority('lab.work', 'lab.verify')")
  List<LabRegister.Case> reported(@PathVariable long itemId, @Valid @RequestBody ReportedForm b) {
    return register.reported(itemId, b.portalRef(), b.note());
  }
}
