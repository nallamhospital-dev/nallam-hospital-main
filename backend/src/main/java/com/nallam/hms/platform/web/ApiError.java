package com.nallam.hms.platform.web;

import java.util.List;

/**
 * The one error body every endpoint returns (docs/ai/08). {@code timestamp} is pre-formatted
 * ISO-8601 with the IST offset so the JSON layer cannot shift it to UTC.
 */
public record ApiError(
    int status,
    String code,
    String message,
    List<FieldError> fieldErrors,
    String traceId,
    String timestamp) {

  public record FieldError(String field, String message) {}
}
