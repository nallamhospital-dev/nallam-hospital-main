package com.nallam.hms.common.bills.web;

import com.nallam.hms.platform.api.settings.SettingsReader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Everything a printed bill or receipt shows about the hospital, read from Settings so the owner
 * changes wording and details without a release (D-044).
 */
@RestController
class PrintProfileController {

  private static final List<String> KEYS =
      List.of(
          "hospital.name",
          "hospital.address",
          "hospital.city",
          "hospital.phone",
          "hospital.gstin",
          "hospital.drugLicence",
          "print.email",
          "print.gstNote",
          "print.receiptNote",
          "print.footerNote",
          "print.paper",
          "billing.discountLimitPct");

  private final SettingsReader settings;

  PrintProfileController(SettingsReader settings) {
    this.settings = settings;
  }

  @GetMapping("/api/v1/print-profile")
  @PreAuthorize("isAuthenticated()")
  Map<String, String> profile() {
    Map<String, String> out = new LinkedHashMap<>();
    KEYS.forEach(k -> out.put(k, settings.text(k).orElse("")));
    return out;
  }
}
