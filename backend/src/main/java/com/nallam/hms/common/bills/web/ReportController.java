package com.nallam.hms.common.bills.web;

import com.nallam.hms.common.bills.application.BillingReports;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Day closing and collections; the service narrows a cashier to their own receipts. */
@RestController
class ReportController {

  private final BillingReports reports;

  ReportController(BillingReports reports) {
    this.reports = reports;
  }

  @GetMapping("/api/v1/reports/collections")
  @PreAuthorize("hasAnyAuthority('reports.view', 'shift.report', 'hospital.closing', 'op.bill')")
  BillingReports.Report collections(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    return reports.collections(from, to);
  }
}
