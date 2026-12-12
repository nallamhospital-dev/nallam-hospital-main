package com.nallam.hms.platform.api.event;

import java.time.Instant;

/** A user completed every sign-in step. */
public record UserSignedIn(long userId, String roleCode, Long workstationId, Instant at) {}
