package com.nallam.hms.platform.tracing;

import java.util.HexFormat;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import org.slf4j.MDC;

/** Creates and reads the trace id that ties one request's logs, errors and audit rows together. */
public final class TraceIds {

  public static final String MDC_KEY = "traceId";
  public static final String REQUEST_HEADER = "X-Request-Id";
  public static final String RESPONSE_HEADER = "X-Trace-Id";

  // An incoming id is copied into every log line, so only a short, plain token is accepted.
  private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9-]{8,64}");

  private TraceIds() {}

  public static String newId() {
    return HexFormat.of().toHexDigits(ThreadLocalRandom.current().nextLong());
  }

  public static String acceptOrCreate(String incoming) {
    return incoming != null && SAFE_ID.matcher(incoming).matches() ? incoming : newId();
  }

  public static String current() {
    String id = MDC.get(MDC_KEY);
    return id != null ? id : "none";
  }
}
