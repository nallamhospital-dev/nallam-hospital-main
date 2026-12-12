package com.nallam.hms.platform.api.error;

import java.util.Locale;
import org.springframework.http.HttpStatus;

/**
 * A stable, UPPER_SNAKE error code with the HTTP status it maps to and the plain-English message
 * shown to the counter user. Each module keeps its codes in one enum implementing this interface.
 */
public interface ErrorCode {

  String name();

  HttpStatus status();

  /** Message template; {@code %s} placeholders are filled from the exception arguments. */
  String messageTemplate();

  default String message(Object... args) {
    return args.length == 0
        ? messageTemplate()
        : String.format(Locale.ROOT, messageTemplate(), args);
  }
}
