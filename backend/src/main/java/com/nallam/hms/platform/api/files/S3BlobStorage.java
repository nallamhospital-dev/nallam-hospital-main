package com.nallam.hms.platform.api.files;

import java.net.URI;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

/**
 * Files in an S3-compatible bucket (D-031). The bucket stays private: browsers never get a bucket
 * link, every download goes through the app's permission check.
 */
final class S3BlobStorage implements BlobStorage {

  private final S3Client s3;
  private final String bucket;

  S3BlobStorage(String endpoint, String region, String bucket, String accessKey, String secretKey) {
    this.bucket = bucket;
    this.s3 =
        S3Client.builder()
            .endpointOverride(URI.create(endpoint))
            .region(Region.of(region))
            .forcePathStyle(true)
            .credentialsProvider(
                StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey)))
            .httpClientBuilder(UrlConnectionHttpClient.builder())
            .build();
  }

  @Override
  public void put(String key, byte[] bytes, String mimeType) {
    s3.putObject(
        PutObjectRequest.builder()
            .bucket(bucket)
            .key(key)
            .contentType(mimeType)
            .serverSideEncryption(ServerSideEncryption.AES256)
            .build(),
        RequestBody.fromBytes(bytes));
  }

  @Override
  public Resource get(String key, long sizeBytes) {
    return new InputStreamResource(
        s3.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build())) {
      @Override
      public long contentLength() {
        return sizeBytes;
      }
    };
  }

  @Override
  public void delete(String key) {
    s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
  }
}
