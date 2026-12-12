package com.nallam.hms.platform.api.files;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.config.HmsProperties;
import com.nallam.hms.platform.settings.SettingsCache;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Saves and opens uploaded files (01-platform §4.10, docs/ai/12): kind checked from the bytes, size
 * within `files.maxSizeMB`, stored as {@code yyyy/MM/<category>/<random>.<ext>} in the local folder
 * or the S3 bucket (FILE_STORAGE, D-031). The calling module checks its own permission first; this
 * class never decides who may see a file.
 */
@Service
public class FileStore {

  private static final Pattern CATEGORY = Pattern.compile("^[A-Z][A-Z0-9_]{1,39}$");
  private static final int NAME_MAX = 200;
  private static final long BYTES_PER_MB = 1024L * 1024L;
  private static final Logger log = LoggerFactory.getLogger(FileStore.class);

  private final JdbcClient jdbc;
  private final SettingsCache settings;
  private final BlobStorage storage;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  FileStore(JdbcClient jdbc, SettingsCache settings, HmsProperties properties, Clock clock) {
    this.jdbc = jdbc;
    this.settings = settings;
    this.storage = storageFor(properties.files());
    this.clock = clock;
  }

  /** A stored file and its bytes, ready to stream to someone allowed to see it. */
  public record Opened(StoredFile file, Resource content) {}

  /**
   * Saves a file inside the caller's transaction. If that transaction rolls back, the bytes on disk
   * are removed again, so no file is left without its row.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public StoredFile save(
      String category,
      String originalName,
      byte[] bytes,
      Set<FileType> allowed,
      long uploadedBy,
      String refType,
      String refId) {
    if (!CATEGORY.matcher(category).matches()) {
      throw new IllegalArgumentException("Bad file category");
    }
    if (bytes == null || bytes.length == 0) {
      throw new BusinessRuleException(FileError.FILE_EMPTY);
    }
    long maxMb = maxSizeMb();
    if (bytes.length > maxMb * BYTES_PER_MB) {
      throw new BusinessRuleException(FileError.FILE_TOO_LARGE, maxMb);
    }
    FileType type =
        FileType.sniff(bytes, originalName)
            .filter(allowed::contains)
            .orElseThrow(
                () ->
                    new BusinessRuleException(
                        FileError.FILE_TYPE_NOT_ALLOWED,
                        allowed.stream()
                            .map(t -> t.name())
                            .sorted()
                            .collect(Collectors.joining(", "))));

    String publicId = HexFormat.of().formatHex(randomBytes(16));
    LocalDate today = LocalDate.now(clock);
    String key =
        String.join(
            "/",
            Integer.toString(today.getYear()),
            String.format(Locale.ROOT, "%02d", today.getMonthValue()),
            category.toLowerCase(Locale.ROOT),
            publicId + "." + type.extension());
    storage.put(key, bytes, type.mimeType());
    removeIfRolledBack(key);

    String name = cleanName(originalName, type);
    KeyHolder generated = new GeneratedKeyHolder();
    jdbc.sql(
            "INSERT INTO files (public_id, name, mime_type, size_bytes, sha256, storage_path,"
                + " category, ref_type, ref_id, uploaded_by) VALUES (:pid, :name, :mime, :size,"
                + " :sha, :path, :cat, :refType, :refId, :by)")
        .param("pid", publicId)
        .param("name", name)
        .param("mime", type.mimeType())
        .param("size", bytes.length)
        .param("sha", sha256(bytes))
        .param("path", key)
        .param("cat", category)
        .param("refType", refType)
        .param("refId", refId)
        .param("by", uploadedBy)
        .update(generated, "id");
    long id = generated.getKeyAs(Number.class).longValue();
    log.info("File stored id={} category={} type={} bytes={}", id, category, type, bytes.length);
    return new StoredFile(
        id, publicId, name, type.mimeType(), bytes.length, category, LocalDateTime.now(clock));
  }

  /** The file by its internal id, for a module that already holds the id in its own row. */
  @Transactional(readOnly = true)
  public Optional<Opened> open(long id) {
    return find("id = :v", id);
  }

  private Optional<Opened> find(String where, Object value) {
    return jdbc.sql(
            "SELECT id, public_id, name, mime_type, size_bytes, category, uploaded_at, storage_path"
                + " FROM files WHERE "
                + where)
        .param("v", value)
        .query(
            (rs, row) ->
                new Opened(
                    new StoredFile(
                        rs.getLong("id"),
                        rs.getString("public_id"),
                        rs.getString("name"),
                        rs.getString("mime_type"),
                        rs.getLong("size_bytes"),
                        rs.getString("category"),
                        rs.getObject("uploaded_at", LocalDateTime.class)),
                    storage.get(rs.getString("storage_path"), rs.getLong("size_bytes"))))
        .optional();
  }

  private long maxSizeMb() {
    return settings.get("files.maxSizeMB").map(s -> Long.parseLong(s.value().strip())).orElse(5L);
  }

  private void removeIfRolledBack(String key) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCompletion(int status) {
            if (status != STATUS_COMMITTED) {
              try {
                storage.delete(key);
              } catch (RuntimeException e) {
                log.warn("Could not remove an unsaved upload", e);
              }
            }
          }
        });
  }

  private static BlobStorage storageFor(HmsProperties.Files files) {
    if ("s3".equalsIgnoreCase(files.storage())) {
      return new S3BlobStorage(
          required(files.s3Endpoint(), "S3_ENDPOINT"),
          files.s3Region(),
          required(files.s3Bucket(), "S3_BUCKET"),
          required(files.s3AccessKeyId(), "S3_ACCESS_KEY_ID"),
          required(files.s3SecretAccessKey(), "S3_SECRET_ACCESS_KEY"));
    }
    return new LocalBlobStorage(required(files.storagePath(), "FILE_STORAGE_PATH"));
  }

  private static String required(String value, String name) {
    if (value == null || value.isBlank()) {
      throw new IllegalStateException(name + " must be set for the chosen file storage");
    }
    return value;
  }

  /** Keeps a readable name for display and downloads, without path parts or control characters. */
  static String cleanName(String originalName, FileType type) {
    String name = originalName == null ? "" : originalName;
    name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
    name = name.replaceAll("[\\p{Cntrl}\"<>|:*?]", "").strip();
    if (name.isEmpty()) {
      name = "file";
    }
    if (!name.toLowerCase(Locale.ROOT).endsWith("." + type.extension())) {
      name = name + "." + type.extension();
    }
    return name.length() <= NAME_MAX ? name : name.substring(name.length() - NAME_MAX);
  }

  private byte[] randomBytes(int count) {
    byte[] out = new byte[count];
    random.nextBytes(out);
    return out;
  }

  private static String sha256(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
