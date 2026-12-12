package com.nallam.hms.platform.api.files;

import org.springframework.core.io.Resource;

/** Where the bytes of uploaded files live: a local folder or an S3-compatible bucket (D-031). */
interface BlobStorage {

  void put(String key, byte[] bytes, String mimeType);

  Resource get(String key, long sizeBytes);

  void delete(String key);
}
