package com.nallam.hms.common.services.web;

import com.nallam.hms.common.services.application.ServiceCounter;
import com.nallam.hms.masters.api.TariffCatalog.TariffRef;
import com.nallam.hms.platform.api.idempotency.Idempotent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Services (K08 §3, D-056). Every rule is checked again in {@link ServiceCounter}. */
@RestController
@RequestMapping("/api/v1/orders")
class ServiceController {

  record LineForm(long tariffId, int qty) {}

  record RequestForm(
      long patientId,
      Long doctorId,
      @NotNull @Size(min = 1, max = 20) List<@Valid @NotNull LineForm> lines) {}

  record ReasonForm(@Size(max = 200) String reason) {}

  record DoneForm(@Size(max = 300) String notes) {}

  record Option(long id, String code, String name, String category, java.math.BigDecimal rate) {}

  private final ServiceCounter counter;

  ServiceController(ServiceCounter counter) {
    this.counter = counter;
  }

  @GetMapping("/requestable")
  @PreAuthorize("hasAuthority('service.request')")
  List<Option> requestable(@RequestParam(defaultValue = "") @Size(max = 60) String q) {
    return counter.requestable(q).stream()
        .map((TariffRef t) -> new Option(t.id(), t.code(), t.name(), t.category(), t.rate()))
        .toList();
  }

  @GetMapping("/advising-doctors")
  @PreAuthorize("hasAuthority('service.request')")
  List<ServiceCounter.AdvisingDoctor> advisingDoctors() {
    return counter.advisingDoctors();
  }

  @PostMapping("/requests")
  @Idempotent
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('service.request')")
  ServiceCounter.Created request(@Valid @RequestBody RequestForm body) {
    return counter.request(
        new ServiceCounter.NewRequest(
            body.patientId(),
            body.doctorId(),
            body.lines().stream()
                .map(l -> new ServiceCounter.RequestLine(l.tariffId(), l.qty()))
                .toList()));
  }

  @PostMapping("/items/{id}/withdraw")
  @PreAuthorize("hasAuthority('service.request')")
  ServiceCounter.Item withdraw(@PathVariable long id, @Valid @RequestBody ReasonForm body) {
    return counter.withdraw(id, body.reason());
  }

  @GetMapping("/advised")
  @PreAuthorize("hasAnyAuthority('hbill.create', 'billing.walkin')")
  List<ServiceCounter.Item> advised(@RequestParam long patientId) {
    return counter.advised(patientId);
  }

  @GetMapping("/service-worklist")
  @PreAuthorize("hasAuthority('orders.view')")
  List<ServiceCounter.Item> worklist() {
    return counter.worklist();
  }

  @PostMapping("/items/{id}/complete")
  @PreAuthorize("hasAuthority('service.work')")
  ServiceCounter.Item complete(@PathVariable long id, @Valid @RequestBody DoneForm body) {
    return counter.complete(id, body.notes());
  }

  @GetMapping("/reconciliation")
  @PreAuthorize("hasAuthority('management.view')")
  ServiceCounter.Reconciliation reconciliation(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    return counter.reconciliation(from, to);
  }
}
