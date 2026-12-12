package com.nallam.hms.platform.api.files;

import java.nio.charset.StandardCharsets;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** Sends a stored file to a browser with headers that stop it being run as a page. */
public final class FileResponses {

  private FileResponses() {}

  /** Images and PDFs open in the browser; spreadsheets are downloaded. */
  public static ResponseEntity<Resource> send(FileStore.Opened opened, CacheControl cache) {
    StoredFile file = opened.file();
    boolean inline =
        file.mimeType().startsWith("image/") || file.mimeType().equals(FileType.PDF.mimeType());
    ContentDisposition disposition =
        (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
            .filename(file.name(), StandardCharsets.UTF_8)
            .build();
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(file.mimeType()))
        .contentLength(file.sizeBytes())
        .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
        .header("X-Content-Type-Options", "nosniff")
        .header(
            "Content-Security-Policy",
            "default-src 'none'; img-src 'self'; style-src 'unsafe-inline'")
        .cacheControl(cache)
        .body(opened.content());
  }

  /** Private files: never kept by shared caches or the browser's disk. */
  public static ResponseEntity<Resource> sendPrivate(FileStore.Opened opened) {
    return send(opened, CacheControl.noStore().cachePrivate());
  }
}
