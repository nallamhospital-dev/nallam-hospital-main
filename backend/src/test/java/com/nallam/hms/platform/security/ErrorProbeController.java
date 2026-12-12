package com.nallam.hms.platform.security;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.CommonError;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.ErrorCode;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.error.PermissionDeniedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Test-only endpoints that raise each kind of failure, to prove the error body is the same. */
@RestController
@RequestMapping("/api/v1/test-probe")
public class ErrorProbeController {

  enum ProbeError implements ErrorCode {
    DISCOUNT_ABOVE_LIMIT(HttpStatus.UNPROCESSABLE_CONTENT, "Discount above %s%% needs approval.");

    private final HttpStatus status;
    private final String template;

    ProbeError(HttpStatus status, String template) {
      this.status = status;
      this.template = template;
    }

    @Override
    public HttpStatus status() {
      return status;
    }

    @Override
    public String messageTemplate() {
      return template;
    }
  }

  record ProbeRequest(@NotBlank String name, @Positive int qty) {}

  @GetMapping("/rule")
  @PreAuthorize("isAuthenticated()")
  String rule() {
    throw new BusinessRuleException(ProbeError.DISCOUNT_ABOVE_LIMIT, 10);
  }

  @PostMapping("/validate")
  @PreAuthorize("isAuthenticated()")
  String validate(@Valid @RequestBody ProbeRequest request) {
    return "ok";
  }

  @GetMapping("/stale")
  @PreAuthorize("isAuthenticated()")
  String stale() {
    throw new OptimisticLockingFailureException("row 42 version 3");
  }

  @GetMapping("/boom")
  @PreAuthorize("isAuthenticated()")
  String boom() {
    throw new IllegalStateException("internal detail that must never reach the browser");
  }

  @GetMapping("/owner-only")
  @PreAuthorize("hasAuthority('reports.view')")
  String ownerOnly() {
    return "ok";
  }

  @GetMapping("/missing")
  @PreAuthorize("isAuthenticated()")
  String missing() {
    throw new NotFoundException();
  }

  @GetMapping("/refused")
  @PreAuthorize("isAuthenticated()")
  String refused() {
    throw new PermissionDeniedException();
  }

  @GetMapping("/conflict")
  @PreAuthorize("isAuthenticated()")
  String conflict() {
    throw new ConflictException(CommonError.STALE_VERSION);
  }

  @GetMapping("/param")
  @PreAuthorize("isAuthenticated()")
  String param(@RequestParam @Positive int qty) {
    return "ok";
  }
}
