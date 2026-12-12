package com.nallam.hms.common.approvals.web;

import com.nallam.hms.common.approvals.application.ApprovalInbox;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The Approvals page (K14 §1). Each type's own responsibility is checked in the service. */
@RestController
@RequestMapping("/api/v1/approvals")
class ApprovalController {

  record Decision(int version, @Size(max = 300) String note) {}

  private final ApprovalInbox inbox;

  ApprovalController(ApprovalInbox inbox) {
    this.inbox = inbox;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('approvals.view')")
  ApprovalInbox.Inbox list() {
    return inbox.inbox();
  }

  @GetMapping("/count")
  @PreAuthorize("hasAuthority('approvals.view')")
  Map<String, Integer> count() {
    return Map.of("count", inbox.count());
  }

  @PostMapping("/{id}/approve")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAuthority('approvals.view')")
  void approve(@PathVariable long id, @Valid @RequestBody Decision body) {
    inbox.approve(id, body.version(), body.note());
  }

  @PostMapping("/{id}/reject")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAuthority('approvals.view')")
  void reject(@PathVariable long id, @Valid @RequestBody Decision body) {
    inbox.reject(id, body.version(), body.note());
  }

  /** Any signed-in requester may withdraw their own; the service checks it is theirs. */
  @PostMapping("/{id}/withdraw")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("isAuthenticated()")
  void withdraw(@PathVariable long id) {
    inbox.withdraw(id);
  }
}
