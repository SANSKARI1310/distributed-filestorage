
package com.codex.filestorage.service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;
import java.util.List;
import org.springframework.stereotype.Service;

import com.codex.filestorage.config.MinioProperties;
import com.codex.filestorage.exception.MinioTransientException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.Http.Method;
import io.minio.ListObjectsArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.ListObjectsArgs;
import io.minio.Result;
import io.minio.messages.Item;
import io.minio.errors.ErrorResponseException;
import com.codex.filestorage.service.MinioObjectPage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
public class MinioService {

    private final MinioClient minioClient;
    private final MinioProperties minioProperties;
    private static final int PAGE_SIZE = 500;

    public String generatePresignedUrl(String storageKey) {
        try {
            return minioClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .method(Method.PUT)
                            .bucket(minioProperties.getBucketName())
                            .object(storageKey)
                            .expiry(15, TimeUnit.MINUTES)
                            .build()
            );
        } catch (Exception e) {
            log.error("Error generating presigned URL for key {}", storageKey, e);
            throw new RuntimeException("Could not generate presigned URL", e);
        }
    }

    public String generateDownloadUrl(String storageKey) {
        try {
            return minioClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .method(Method.GET)
                            .bucket(minioProperties.getBucketName())
                            .object(storageKey)
                            .expiry(15, TimeUnit.MINUTES)
                            .build()
            );
        } catch (Exception e) {
            log.error("Error generating download URL for key {}", storageKey, e);
            throw new RuntimeException("Could not generate download URL", e);
        }
    }

    public void deleteFile(String storageKey) {
        try {
            minioClient.removeObject(
                    RemoveObjectArgs.builder()
                            .bucket(minioProperties.getBucketName())
                            .object(storageKey)
                            .build()
            );
        } catch (Exception e) {
            log.error("Failed to delete file {}", storageKey, e);
            throw new RuntimeException("Failed to delete file", e);
        }
    }

    public boolean objectExists(String storageKey) {
        try {
            minioClient.statObject(
                    StatObjectArgs.builder()
                            .bucket(minioProperties.getBucketName())
                            .object(storageKey)
                            .build()
            );

            return true;

        } catch (ErrorResponseException e) {

            String code = e.errorResponse().code();

            if ("NoSuchKey".equals(code) || "NoSuchObject".equals(code)) {
                return false;
            }

            throw new RuntimeException("Could not verify uploaded object", e);

        } catch (Exception e) {
            throw new RuntimeException("Could not verify uploaded object", e);
        }
    }

    @CircuitBreaker(name = "minioMetaData")
    @Retry(name = "minioMetadata")
    public OptionalLong getObjectSizeIfExists(String storageKey) {
        try {
            StatObjectResponse stat = minioClient.statObject(
                    StatObjectArgs.builder()
                            .bucket(minioProperties.getBucketName())
                            .object(storageKey)
                            .build()
            );

            return OptionalLong.of(stat.size());

        } catch (ErrorResponseException e) {

            String code = e.errorResponse().code();

            // Missing object is an expected result.
            if ("NoSuchKey".equals(code) || "NoSuchObject".equals(code)) {
                return OptionalLong.empty();
            }

            // Retry known transient MinIO errors.
            if ("InternalError".equals(code)
                    || "SlowDown".equals(code)
                    || "ServiceUnavailable".equals(code)
                    || "RequestTimeout".equals(code)) {

                throw new MinioTransientException(
                        "Temporary MinIO failure while checking object",
                        e
                );
            }

            throw new RuntimeException(
                    "MinIO rejected the metadata request", e
            );

        } catch (Exception e) {

            if (isNetworkFailure(e)) {
                throw new MinioTransientException(
                        "Network failure while communicating with MinIO",
                        e
                );
            }

            throw new RuntimeException(
                    "Could not retrieve object metadata", e
            );
        }
    }

    private boolean isNetworkFailure(Throwable error) {
        while (error != null) {
            if (error instanceof IOException) {
                return true;
            }

            error = error.getCause();
        }

        return false;
    }

    public Iterable<Result<Item>> listObjects() {
    return minioClient.listObjects(
            ListObjectsArgs.builder()
                    .bucket(minioProperties.getBucketName())
                    .recursive(true)
                    .build()
    );
    }

    public MinioObjectPage listObjectKeys(String startAfter) {

        try {
                ListObjectsArgs.Builder args = ListObjectsArgs.builder()
                    .bucket(minioProperties.getBucketName())
                    .recursive(true)
                    .maxKeys(PAGE_SIZE + 1);

                if (startAfter != null && !startAfter.isBlank()) {
                    args.startAfter(startAfter);
                }

            Iterable<Result<Item>> results =
                minioClient.listObjects(args.build());

            List<String> keys = new ArrayList<>(PAGE_SIZE);
            boolean hasMore = false;

            for (Result<Item> result : results) {

                Item item = result.get();

                if (keys.size() == PAGE_SIZE) {
                    hasMore = true;
                    break;
                }

                keys.add(item.objectName());
            }

            String nextCursor = hasMore
                ? keys.get(keys.size() - 1)
                : null;

            return new MinioObjectPage(keys, nextCursor);

        } catch (Exception e) {
            log.error("Failed to list MinIO objects", e);
            throw new RuntimeException("Could not list MinIO objects", e);
        }
    }
}
