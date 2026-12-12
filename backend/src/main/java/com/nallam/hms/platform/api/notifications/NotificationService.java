package com.nallam.hms.platform.api.notifications;

/** Sends bell messages; implemented by platform (01-platform §4.9). */
public interface NotificationService {

  /** Stores the message in the caller's transaction; open screens hear of it once that commits. */
  long send(Notice notice);

  /** Closes every open message of this type about this work, e.g. when the approval is decided. */
  void close(String type, String refId);
}
