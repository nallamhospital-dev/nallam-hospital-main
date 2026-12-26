package com.nallam.hms.store.web;

import com.nallam.hms.store.application.TestDataClearing;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Staging and laptops only (D-060): production has no such address, because it refuses to start
 * with {@code hms.deployment.environment=STAGING}. {@code grn.create} is held by the Owner and the
 * Store in-charge only.
 */
@RestController
@RequestMapping("/api/v1/store/test-data")
@ConditionalOnProperty(name = "hms.deployment.environment", havingValue = "STAGING")
class TestDataController {

  record ClearRequest(@NotNull Boolean itemsToo) {}

  private final TestDataClearing clearing;

  TestDataController(TestDataClearing clearing) {
    this.clearing = clearing;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('grn.create')")
  TestDataClearing.Summary preview() {
    return clearing.preview();
  }

  @PostMapping("/clear")
  @PreAuthorize("hasAuthority('grn.create')")
  TestDataClearing.Summary clear(@Valid @RequestBody ClearRequest request) {
    return clearing.clear(request.itemsToo());
  }
}
