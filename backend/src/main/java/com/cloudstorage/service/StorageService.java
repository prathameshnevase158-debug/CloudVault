
package com.cloudstorage.service;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

@Service
public class StorageService {

    private final S3Client client;
    private final S3Presigner presigner;
    private final String bucket;

    public StorageService(
            S3Client client,
            @Value("${app.aws-region}") String region,
            @Value("${app.s3-bucket}") String bucket) {

        this.client = client;

        this.presigner = S3Presigner.builder()
                .region(Region.of(region))
                .build();

        this.bucket = bucket;
    }

    public String putUrl(String key, String type) {
        configured();

        return presigner.presignPutObject(
                PutObjectPresignRequest.builder()
                        .signatureDuration(Duration.ofMinutes(15))
                        .putObjectRequest(
                                PutObjectRequest.builder()
                                        .bucket(bucket)
                                        .key(key)
                                        .contentType(type)
                                        .build())
                        .build())
                .url()
                .toString();
    }

    public String getUrl(String key) {
        configured();

        return presigner.presignGetObject(
                GetObjectPresignRequest.builder()
                        .signatureDuration(Duration.ofMinutes(15))
                        .getObjectRequest(
                                GetObjectRequest.builder()
                                        .bucket(bucket)
                                        .key(key)
                                        .build())
                        .build())
                .url()
                .toString();
    }

    public boolean exists(String key) {
        configured();

        try {
            client.headObject(
                    HeadObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .build());

            return true;

        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }

    public long objectSize(String key) {
        configured();

        return client.headObject(
                HeadObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .build())
                .contentLength();
    }

    public void delete(String key) {
        configured();

        client.deleteObject(
                DeleteObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .build());
    }

    private void configured() {
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalStateException(
                    "S3_BUCKET is not configured");
        }
    }
}
