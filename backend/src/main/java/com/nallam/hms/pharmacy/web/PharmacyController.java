package com.nallam.hms.pharmacy.web;

import com.nallam.hms.common.payments.api.PaymentService.Part;
import com.nallam.hms.pharmacy.application.PharmacyInsights;
import com.nallam.hms.pharmacy.application.PharmacyViews;
import com.nallam.hms.pharmacy.application.Refunds;
import com.nallam.hms.pharmacy.application.Sales;
import com.nallam.hms.pharmacy.application.StockCounts;
import com.nallam.hms.pharmacy.infrastructure.SaleStore;
import com.nallam.hms.platform.api.idempotency.Idempotent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.springframework.format.annotation.DateTimeFormat;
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

/** Pharmacy counter (K10). The services recheck each rule; these only check who may ask. */
@RestController
@RequestMapping("/api/v1/pharmacy")
class PharmacyController {

  record LineForm(Long itemId, Long batchId, @NotNull BigDecimal qty, Long orderItemId) {}

  record SaleForm(
      Long patientId,
      @Size(max = 100) String customerName,
      @Size(max = 10) String customerPhone,
      Long doctorId,
      @Size(max = 100) String outsideDoctor,
      @NotNull @Size(min = 1, max = 100) List<@Valid @NotNull LineForm> lines,
      @Size(max = 4) List<Part> payment) {}

  record PayForm(@NotNull @Size(min = 1, max = 4) List<Part> payment) {}

  record ReturnLineForm(
      long saleLineId, @NotNull BigDecimal qty, @Size(max = 12) String disposition) {}

  record ReturnForm(
      @Size(max = 200) String reason,
      @NotNull @Size(min = 1, max = 100) List<@Valid @NotNull ReturnLineForm> lines) {}

  record CancelForm(int version, @Size(max = 200) String reason) {}

  record RefundForm(@NotNull Part payment) {}

  record CountLineForm(long itemId, @NotNull BigDecimal counted, @Size(max = 200) String remark) {}

  record CountForm(@NotNull @Size(min = 1, max = 200) List<@Valid @NotNull CountLineForm> lines) {}

  record ReviewForm(@Size(max = 200) String note) {}

  private final Sales sales;
  private final Refunds refunds;
  private final StockCounts counts;
  private final PharmacyInsights insights;

  PharmacyController(Sales sales, Refunds refunds, StockCounts counts, PharmacyInsights insights) {
    this.sales = sales;
    this.refunds = refunds;
    this.counts = counts;
    this.insights = insights;
  }

  @GetMapping("/shelf")
  @PreAuthorize("hasAuthority('pharmacy.bill')")
  List<PharmacyViews.ShelfItem> shelf(@RequestParam @Size(min = 2, max = 60) String q) {
    return sales.search(q);
  }

  @GetMapping("/shelf/items")
  @PreAuthorize("hasAuthority('pharmacy.bill')")
  List<PharmacyViews.ShelfItem> shelfItems(@RequestParam @Size(min = 1, max = 100) Set<Long> ids) {
    return sales.shelfOf(ids);
  }

  @GetMapping("/patients/{patientId}/sales")
  @PreAuthorize("hasAnyAuthority('pharmacy.bill', 'pharmacy.history')")
  PharmacyViews.PatientSales patientSales(@PathVariable long patientId) {
    return sales.ofPatient(patientId);
  }

  @GetMapping("/scan")
  @PreAuthorize("hasAuthority('pharmacy.bill')")
  ResponseEntity<PharmacyViews.Scan> scan(@RequestParam @Size(min = 1, max = 60) String code) {
    return sales.scan(code).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
  }

  @GetMapping("/prescriptions")
  @PreAuthorize("hasAuthority('pharmacy.bill')")
  List<PharmacyViews.Prescription> prescriptions(@RequestParam long patientId) {
    return sales.prescriptions(patientId);
  }

  @PostMapping("/sales")
  @Idempotent
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('pharmacy.bill')")
  PharmacyViews.Sale sell(@Valid @RequestBody SaleForm f) {
    return sales.create(
        new Sales.NewSale(
            f.patientId(),
            f.customerName(),
            f.customerPhone(),
            f.doctorId(),
            f.outsideDoctor(),
            f.lines().stream()
                .map(l -> new Sales.NewLine(l.itemId(), l.batchId(), l.qty(), l.orderItemId()))
                .toList(),
            f.payment()));
  }

  @GetMapping("/sales")
  @PreAuthorize("hasAnyAuthority('pharmacy.bill', 'pharmacy.history')")
  PharmacyViews.Page register(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) @Size(max = 60) String q,
      @RequestParam(required = false) String status,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return sales.register(
        new SaleStore.Filter(
            from,
            to,
            q == null || q.isBlank() ? null : q.strip(),
            status == null || status.isBlank() ? null : status),
        Math.max(0, Math.min(page, 100_000)),
        Math.max(1, Math.min(size, 100)));
  }

  @GetMapping("/sales/{id}")
  @PreAuthorize("hasAnyAuthority('pharmacy.bill', 'pharmacy.history', 'pharmacy.return.approve')")
  PharmacyViews.Sale sale(@PathVariable long id) {
    return sales.view(id);
  }

  @GetMapping("/sales/by-no/{billNo}")
  @PreAuthorize("hasAnyAuthority('pharmacy.bill', 'pharmacy.history', 'pharmacy.return.approve')")
  PharmacyViews.Sale saleByNo(@PathVariable @Size(max = 20) String billNo) {
    return sales.viewByNo(billNo);
  }

  @PostMapping("/sales/{id}/payments")
  @Idempotent
  @PreAuthorize("hasAnyAuthority('pharmacy.bill', 'pharmacy.payment.collect')")
  PharmacyViews.Sale collect(@PathVariable long id, @Valid @RequestBody PayForm f) {
    return sales.collect(id, f.payment());
  }

  @PostMapping("/sales/{id}/returns")
  @Idempotent
  @PreAuthorize("hasAuthority('pharmacy.return.request')")
  PharmacyViews.Sale requestReturn(@PathVariable long id, @Valid @RequestBody ReturnForm f) {
    return refunds.requestReturn(
        id,
        f.reason(),
        f.lines().stream()
            .map(l -> new Refunds.ReturnLineInput(l.saleLineId(), l.qty(), l.disposition()))
            .toList());
  }

  @PostMapping("/sales/{id}/cancel")
  @PreAuthorize("hasAuthority('pharmacy.cancel.request')")
  PharmacyViews.Sale requestCancel(@PathVariable long id, @Valid @RequestBody CancelForm f) {
    return refunds.requestCancel(id, f.version(), f.reason());
  }

  @PostMapping("/sales/{id}/refund")
  @Idempotent
  @PreAuthorize("hasAuthority('pharmacy.bill')")
  PharmacyViews.Sale refund(@PathVariable long id, @Valid @RequestBody RefundForm f) {
    return refunds.payRefund(id, f.payment());
  }

  @GetMapping("/refunds-due")
  @PreAuthorize("hasAuthority('pharmacy.bill')")
  List<PharmacyViews.Row> refundsDue() {
    return sales.refundsDue();
  }

  @GetMapping("/receipt-profile")
  @PreAuthorize("hasAnyAuthority('pharmacy.bill', 'pharmacy.history')")
  PharmacyViews.Receipt receiptProfile() {
    return sales.receiptProfile();
  }

  @GetMapping("/count")
  @PreAuthorize("hasAnyAuthority('stockcount.do', 'stockcount.review')")
  PharmacyViews.Count count() {
    return counts.today();
  }

  @PostMapping("/count")
  @PreAuthorize("hasAuthority('stockcount.do')")
  PharmacyViews.Count submitCount(@Valid @RequestBody CountForm f) {
    return counts.submit(
        f.lines().stream()
            .map(l -> new StockCounts.CountInput(l.itemId(), l.counted(), l.remark()))
            .toList());
  }

  @GetMapping("/counts/waiting")
  @PreAuthorize("hasAuthority('stockcount.review')")
  List<PharmacyViews.Count> countsWaiting() {
    return counts.waiting();
  }

  @PostMapping("/counts/{id}/review")
  @PreAuthorize("hasAuthority('stockcount.review')")
  PharmacyViews.Count review(@PathVariable long id, @Valid @RequestBody ReviewForm f) {
    return counts.review(id, f.note());
  }

  @GetMapping("/insights")
  @PreAuthorize("hasAnyAuthority('pharmacy.dashboard', 'reports.view')")
  PharmacyViews.Insights insights(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    LocalDate start = from.isBefore(to.minusDays(366)) ? to.minusDays(366) : from;
    return insights.between(start, to);
  }
}
