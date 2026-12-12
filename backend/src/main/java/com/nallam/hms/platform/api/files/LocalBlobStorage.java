package com.nallam.hms.platform.api.files;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

/** Files under FILE_STORAGE_PATH, outside the web root (docs/ai/12). */
final class LocalBlobStorage implements BlobStorage {

  private final Path root;

  LocalBlobStorage(String storagePath) {
    this.root = Path.of(storagePath).toAbsolutePath().normalize();
  }

  @Override
  public void put(String key, byte[] bytes, String mimeType) {
    Path target = inside(key);
    try {
      Files.createDirectories(target.getParent());
      Path temp = Files.createTempFile(target.getParent(), ".upload-", ".part");
      Files.write(temp, bytes);
      Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
    } catch (IOException e) {
      throw new UncheckedIOException("Could not store the uploaded file", e);
    }
  }

  @Override
  public Resource get(String key, long sizeBytes) {
    return new FileSystemResource(inside(key));
  }

  @Override
  public void delete(String key) {
    try {
      Files.deleteIfExists(inside(key));
    } catch (IOException e) {
      throw new UncheckedIOException("Could not remove a stored file", e);
    }
  }

  /** Every key is checked to stay under the storage folder. */
  private Path inside(String key) {
    Path resolved = root.resolve(key).normalize();
    if (!resolved.startsWith(root)) {
      throw new IllegalStateException("File path leaves the storage folder");
    }
    return resolved;
  }
}
