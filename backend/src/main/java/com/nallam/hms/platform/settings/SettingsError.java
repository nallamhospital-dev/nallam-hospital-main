package com.nallam.hms.platform.settings;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum SettingsError implements ErrorCode {
  UNKNOWN_SETTING(HttpStatus.UNPROCESSABLE_CONTENT, "This setting cannot be changed here: %s."),
  INVALID_VALUE(HttpStatus.UNPROCESSABLE_CONTENT, "The value for %s is not valid."),
  NETWORK_INVALID(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Enter an IP address such as 117.193.52.40, or a range such as 49.204.118.0/24."),
  NETWORK_TOO_WIDE(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "This range is too wide to mean the hospital. Use /16 or narrower (IPv6: /48 or narrower)."),
  NETWORK_EXISTS(HttpStatus.CONFLICT, "This address is already on the list."),
  WOULD_LOCK_YOU_OUT(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "You are not on an allowed network now, so this would stop you signing in. Add this network first.");

  private final HttpStatus status;
  private final String messageTemplate;

  SettingsError(HttpStatus status, String messageTemplate) {
    this.status = status;
    this.messageTemplate = messageTemplate;
  }

  @Override
  public HttpStatus status() {
    return status;
  }

  @Override
  public String messageTemplate() {
    return messageTemplate;
  }
}
