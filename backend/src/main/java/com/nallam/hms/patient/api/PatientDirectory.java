package com.nallam.hms.patient.api;

import java.util.Optional;

public interface PatientDirectory {

  Optional<PatientRef> byId(long id);

  /** For a scanned patient card. */
  Optional<PatientRef> byUhid(String uhid);
}
