package com.nallam.hms.platform.api.security;

import java.util.List;
import java.util.Optional;

/**
 * Who may sign a lab report (01-platform §19): marked signatory, with qualification and reg. no.
 */
public interface Signatories {

  record Signatory(
      long userId, String name, String qualification, String councilRegNo, Long signatureFileId) {}

  /** Empty when the user is not an authorised signatory. */
  Optional<Signatory> of(long userId);

  /** Signatories (not switched off) whose role holds the permission. */
  List<Signatory> holding(String permission);
}
