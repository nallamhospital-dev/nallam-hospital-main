package com.nallam.hms.platform.api.event;

import java.time.Instant;

/** A user signed out themself (session expiry does not publish this). */
public record UserSignedOut(long userId, Instant at) {}
