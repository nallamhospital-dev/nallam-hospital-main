package com.nallam.hms.platform.api.idempotency;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * On a controller method that moves money or stock, or creates a record: a request repeated with
 * the same {@code Idempotency-Key} header gets the first answer and changes nothing. The method and
 * the kept answer share one transaction, so never use it where the answer holds a secret.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Idempotent {}
