package com.nallam.hms.platform.api.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Talks to the real lower-environment bucket (D-031). Runs only where S3_* are set, e.g. on the dev
 * PC with .env loaded; CI has no keys and skips it.
 */
@EnabledIfEnvironmentVariable(named = "S3_BUCKET", matches = ".+")
class S3BlobStorageCheckIT {

  @Test
  void storesReadsAndRemovesAFile() throws Exception {
    S3BlobStorage storage =
        new S3BlobStorage(
            System.getenv("S3_ENDPOINT"),
            System.getenv().getOrDefault("S3_REGION", "auto"),
            System.getenv("S3_BUCKET"),
            System.getenv("S3_ACCESS_KEY_ID"),
            System.getenv("S3_SECRET_ACCESS_KEY"));
    String key = "checks/" + UUID.randomUUID() + ".png";
    byte[] bytes = HexFormat.of().parseHex("89504e470d0a1a0a0102030405");

    storage.put(key, bytes, "image/png");
    try (var in = storage.get(key, bytes.length).getInputStream()) {
      assertThat(in.readAllBytes()).isEqualTo(bytes);
    }
    storage.delete(key);
    assertThatThrownBy(() -> storage.get(key, bytes.length).getInputStream().readAllBytes())
        .isInstanceOf(Exception.class);
  }
}
