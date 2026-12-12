package com.nallam.hms.platform.api.numbers;

/**
 * Every visible number of K17: its text before the digits, how many digits, and when it starts
 * again from 1. `{yyyy}` in the prefix becomes the business date's year.
 */
public enum NumberKey {
  PATIENT("NH-UH-", 6, Reset.NEVER),
  OP_TOKEN("", 3, Reset.DAILY),
  OP_BILL("OB-{yyyy}-", 5, Reset.YEARLY),
  HOSPITAL_BILL("HB-{yyyy}-", 5, Reset.YEARLY),
  PHARMACY_BILL("PB-{yyyy}-", 5, Reset.YEARLY),
  RECEIPT("RCT-{yyyy}-", 6, Reset.YEARLY),
  IP_ADMISSION("IPA-{yyyy}-", 4, Reset.YEARLY),
  INTERIM_BILL("INT-{yyyy}-", 4, Reset.YEARLY),
  IP_FINAL_BILL("IPB-{yyyy}-", 4, Reset.YEARLY),
  WARD_INDENT("IND-{yyyy}-", 4, Reset.YEARLY),
  GRN("GRN-{yyyy}-", 4, Reset.YEARLY),
  STOCK_REQUEST("REQ-{yyyy}-", 4, Reset.YEARLY),
  STOCK_TRANSFER("TRF-{yyyy}-", 4, Reset.YEARLY),
  STOCK_ADJUSTMENT("ADJ-{yyyy}-", 4, Reset.YEARLY),
  PHARMACY_RETURN("RET-{yyyy}-", 4, Reset.YEARLY),
  LAB_SID("", 8, Reset.NEVER),
  LAB_ORDER("ORD-", 5, Reset.NEVER),
  LAB_REPORT("LR-{yyyy}-", 5, Reset.YEARLY),
  LAB_INDENT("LI-{yyyy}-", 4, Reset.YEARLY),
  KIT_MOVEMENT("KMV-", 5, Reset.NEVER),
  KIT_COUNT("KC-", 4, Reset.NEVER),
  MESSAGE("MSG-", 5, Reset.NEVER),
  MRD_RECORD("MRD/{yyyy}/", 5, Reset.YEARLY),
  DISCHARGE_SUMMARY("DS-", 4, Reset.NEVER),
  MRD_RETRIEVAL("RTV-", 4, Reset.NEVER),
  PACKAGE_ENROLMENT("PP-", 4, Reset.NEVER),
  SHIFT("SFT-", 5, Reset.NEVER),
  NOTIFICATION("NTF-", 5, Reset.NEVER);

  public enum Reset {
    NEVER,
    YEARLY,
    DAILY
  }

  private final String prefix;
  private final int digits;
  private final Reset reset;

  NumberKey(String prefix, int digits, Reset reset) {
    this.prefix = prefix;
    this.digits = digits;
    this.reset = reset;
  }

  public String prefix() {
    return prefix;
  }

  public int digits() {
    return digits;
  }

  public Reset reset() {
    return reset;
  }
}
