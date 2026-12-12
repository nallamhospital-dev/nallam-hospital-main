package com.nallam.hms.common.shifts.api;

/**
 * A cashier closed a shift (with or without a handover); published inside the closing transaction.
 */
public record ShiftClosed(long shiftId, String shiftNo, long userId, boolean handover) {}
