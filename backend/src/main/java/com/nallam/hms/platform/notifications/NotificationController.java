package com.nallam.hms.platform.notifications;

import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.auth.AuthenticatedUser;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** The bell: own messages, read marks, and the live line (01-platform §8). */
@RestController
@Validated
class NotificationController {

  record Inbox(long unread, List<NotificationStore.Item> items) {}

  private final NotificationStore store;
  private final LiveUpdates live;

  NotificationController(NotificationStore store, LiveUpdates live) {
    this.store = store;
    this.live = live;
  }

  @GetMapping("/api/v1/notifications")
  @PreAuthorize("hasAuthority('STAGE_FULL')")
  Inbox inbox(
      @AuthenticationPrincipal AuthenticatedUser me,
      Authentication auth,
      @RequestParam(defaultValue = "8") @Min(1) @Max(100) int limit) {
    NotificationStore.Reader reader = readerOf(me, auth);
    return new Inbox(store.unread(reader), store.latest(reader, limit));
  }

  @PostMapping("/api/v1/notifications/{id}/read")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAuthority('STAGE_FULL')")
  void read(
      @AuthenticationPrincipal AuthenticatedUser me, Authentication auth, @PathVariable long id) {
    if (!store.markRead(readerOf(me, auth), id)) {
      throw new NotFoundException();
    }
  }

  @PostMapping("/api/v1/notifications/read-all")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAuthority('STAGE_FULL')")
  void readAll(@AuthenticationPrincipal AuthenticatedUser me, Authentication auth) {
    store.markAllRead(readerOf(me, auth));
  }

  @GetMapping(path = "/api/v1/events/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  @PreAuthorize("hasAuthority('STAGE_FULL')")
  SseEmitter stream(@AuthenticationPrincipal AuthenticatedUser me, Authentication auth) {
    return live.open(readerOf(me, auth));
  }

  private static NotificationStore.Reader readerOf(AuthenticatedUser me, Authentication auth) {
    boolean all =
        auth.getAuthorities().stream().anyMatch(a -> "alerts.all".equals(a.getAuthority()));
    return new NotificationStore.Reader(me.userId(), me.roleId(), all);
  }
}
