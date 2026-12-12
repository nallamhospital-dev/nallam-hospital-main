package com.nallam.hms.platform.notifications;

import com.nallam.hms.platform.api.event.UserSignedOut;
import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * The live line from the server to open screens (01-platform §4.9). It only says "something new for
 * you"; the screen then asks for its messages through the normal, permission-checked endpoint, so
 * no message text travels on this line.
 */
@Component
class LiveUpdates {

  /** Browsers reconnect by themselves when the line ends. */
  private static final Duration LINE_LIFETIME = Duration.ofMinutes(10);

  private record Listener(SseEmitter emitter, NotificationStore.Reader reader) {}

  private final Set<Listener> listeners = new CopyOnWriteArraySet<>();

  SseEmitter open(NotificationStore.Reader reader) {
    SseEmitter emitter = new SseEmitter(LINE_LIFETIME.toMillis());
    Listener listener = new Listener(emitter, reader);
    listeners.add(listener);
    emitter.onCompletion(() -> listeners.remove(listener));
    // Completing here ends the line normally; left open, Spring raises a timeout error that has
    // no JSON reader on an event stream and fills the log once a minute per open screen.
    emitter.onTimeout(
        () -> {
          listeners.remove(listener);
          emitter.complete();
        });
    emitter.onError(e -> listeners.remove(listener));
    send(listener, "ready");
    return emitter;
  }

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
  void onSent(NotificationStore.Sent sent) {
    for (Listener listener : listeners) {
      NotificationStore.Reader r = listener.reader();
      if (r.seesAll()
          || sent.roleIds().contains(r.roleId())
          || (sent.targetUserId() != null && sent.targetUserId() == r.userId())) {
        send(listener, "notifications");
      }
    }
  }

  /** A signed-out person's open screens stop listening; a later sign-in opens a new line. */
  @EventListener
  void onSignedOut(UserSignedOut signedOut) {
    closeAll(signedOut.userId());
  }

  void closeAll(long userId) {
    for (Listener listener : listeners) {
      if (listener.reader().userId() == userId) {
        listener.emitter().complete();
        listeners.remove(listener);
      }
    }
  }

  private void send(Listener listener, String name) {
    try {
      listener.emitter().send(SseEmitter.event().name(name).data(name));
    } catch (IOException | IllegalStateException e) {
      listeners.remove(listener);
    }
  }
}
