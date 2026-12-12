package com.nallam.hms.platform.audit;

import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.network.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Audit Log (01-platform §8: `/audit-logs`, `audit.view`) and the profile's own activity. */
@RestController
class AuditLogController {

  private final AuditLogService logs;
  private final ClientIpResolver clientIp;

  AuditLogController(AuditLogService logs, ClientIpResolver clientIp) {
    this.logs = logs;
    this.clientIp = clientIp;
  }

  @GetMapping("/api/v1/audit-logs")
  @PreAuthorize("hasAuthority('audit.view')")
  AuditLogService.Page search(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) Long userId,
      @RequestParam(required = false) String action,
      @RequestParam(required = false) String entity,
      @RequestParam(required = false) String reference,
      @RequestParam(defaultValue = "0") int page) {
    return logs.search(logs.defaults(from, to, userId, action, entity, reference), page);
  }

  @GetMapping(path = "/api/v1/audit-logs", params = "format=csv")
  @PreAuthorize("hasAuthority('audit.view')")
  void export(
      @AuthenticationPrincipal AuthenticatedUser me,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) Long userId,
      @RequestParam(required = false) String action,
      @RequestParam(required = false) String entity,
      @RequestParam(required = false) String reference,
      HttpServletRequest request,
      HttpServletResponse response)
      throws IOException {
    AuditLogService.Filter filter = logs.defaults(from, to, userId, action, entity, reference);
    java.io.StringWriter body = new java.io.StringWriter();
    logs.export(filter, me, clientIp.resolve(request), body);
    response.setContentType("text/csv;charset=UTF-8");
    response.setHeader(
        HttpHeaders.CONTENT_DISPOSITION,
        "attachment; filename=\"audit-log-" + filter.from() + "-to-" + filter.to() + ".csv\"");
    response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    response.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));
  }

  @GetMapping("/api/v1/audit-logs/choices")
  @PreAuthorize("hasAuthority('audit.view')")
  AuditLogService.Choices choices() {
    return logs.choices();
  }

  @GetMapping("/api/v1/audit-logs/chain")
  @PreAuthorize("hasAuthority('audit.view')")
  AuditLogService.ChainStatus chain() {
    return logs.chain();
  }

  @GetMapping("/api/v1/auth/me/activity")
  @PreAuthorize("hasAuthority('STAGE_FULL')")
  List<AuditLogService.Activity> mine(@AuthenticationPrincipal AuthenticatedUser me) {
    return logs.mine(me.userId());
  }
}
