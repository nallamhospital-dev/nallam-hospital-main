package com.nallam.hms.platform.api.files;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum FileError implements ErrorCode {
  FILE_EMPTY(HttpStatus.UNPROCESSABLE_CONTENT, "The file is empty."),
  FILE_TOO_LARGE(HttpStatus.UNPROCESSABLE_CONTENT, "The file is larger than %s MB."),
  FILE_TYPE_NOT_ALLOWED(
      HttpStatus.UNPROCESSABLE_CONTENT, "Only these files can be added here: %s.");

  private final HttpStatus status;
  private final String messageTemplate;

  FileError(HttpStatus status, String messageTemplate) {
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
