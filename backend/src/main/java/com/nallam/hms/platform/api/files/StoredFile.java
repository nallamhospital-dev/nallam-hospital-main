package com.nallam.hms.platform.api.files;

import java.time.LocalDateTime;

/** A saved upload. {@code publicId} is the only id that leaves the server. */
public record StoredFile(
    long id,
    String publicId,
    String name,
    String mimeType,
    long sizeBytes,
    String category,
    LocalDateTime uploadedAt) {}
