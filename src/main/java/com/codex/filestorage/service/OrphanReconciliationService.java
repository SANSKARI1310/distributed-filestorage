
package com.codex.filestorage.service;

import com.codex.filestorage.entity.UploadStatus;
import com.codex.filestorage.repository.FileMetadataRepository;
import com.codex.filestorage.repository.StorageObjectMetadata;
import com.codex.filestorage.dto.MissingObjectCheckResult;
import com.codex.filestorage.dto.OrphanReconciliationResult;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.Sort;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class OrphanReconciliationService {

    private final MinioService minioService;
    private final FileMetadataRepository fileMetadataRepository;

    public OrphanReconciliationResult comparePage(String cursor) {

        // 1. Fetch one bounded page from MinIO
        MinioObjectPage page = minioService.listObjectKeys(cursor);

        List<MinioObjectInfo> objects = page.objects();

        if (objects.isEmpty()) {
            return new OrphanReconciliationResult(
                List.of(), List.of(), List.of() , null
            );
        }

        // 2. Extract storage keys for the DB query
        List<String> objectKeys = objects.stream()
            .map(MinioObjectInfo::storageKey)
            .toList();

        // 3. Fetch matching DB records in one query
        List<StorageObjectMetadata> metadata =
            fileMetadataRepository.findAllByStorageKeyIn(objectKeys);

        // 4. Build a lookup map
        Map<String, StorageObjectMetadata> metadataMap =
            metadata.stream().collect(Collectors.toMap(
                StorageObjectMetadata::getStorageKey,
                item -> item
            ));

        Set<String> orphanCandidates = new HashSet<>();
        Set<String> cleanupCandidates = new HashSet<>();
        Set<String> validObjects = new HashSet<>();

        // 5. Compare MinIO objects against DB metadata
        for (MinioObjectInfo object : objects) {

            String objectKey = object.storageKey();

            StorageObjectMetadata dbObject =
                metadataMap.get(objectKey);

            // Object exists in MinIO but not in PostgreSQL
            if (dbObject == null) {
                if (isOldEnoughToDelete(object)) {
                    orphanCandidates.add(objectKey);
                }
                continue;
            }

            // Object belongs to a deleted file
            if (Boolean.TRUE.equals(dbObject.getIsDeleted())) {
                cleanupCandidates.add(objectKey);
                continue;
            }

            // Object belongs to an upload that failed
            if (dbObject.getUploadStatus() == UploadStatus.FAILED) {
                cleanupCandidates.add(objectKey);
                continue;
            }

            // Completed or pending uploads are retained
            validObjects.add(objectKey);
        }

        log.info(
            "Reconciliation page: scanned={}, valid={}, orphanCandidates={}, cleanupCandidates={}",
            objects.size(),
            validObjects.size(),
            orphanCandidates.size(),
            cleanupCandidates.size()
        );

        return new OrphanReconciliationResult(
            List.copyOf(orphanCandidates),
            List.copyOf(cleanupCandidates),
            List.copyOf(validObjects),
            page.nextStartAfter()
        );
    }

    private boolean isOldEnoughToDelete(MinioObjectInfo object) {
        return object.lastModified()
            .isBefore(ZonedDateTime.now().minusHours(1));
    }


    public MissingObjectCheckResult detectMissingObjects(int pageNumber) {

    Slice<StorageObjectMetadata> metadata =
        fileMetadataRepository.findByUploadStatusAndIsDeletedFalse(
            UploadStatus.COMPLETED,
            PageRequest.of(
                pageNumber,
                100,
                Sort.by("id").ascending()
            )
        );

    List<String> missingObjects = new ArrayList<>();

    for (StorageObjectMetadata file : metadata.getContent()) {

        if (!minioService.objectExists(file.getStorageKey())) {

            log.error(
                "DATA INTEGRITY ISSUE: Completed file missing from MinIO. storageKey={}",
                file.getStorageKey()
            );

            missingObjects.add(file.getStorageKey());
        }
    }

    return new MissingObjectCheckResult(
        List.copyOf(missingObjects),
        metadata.hasNext()
    );
}

    public void deleteEligibleObjects(OrphanReconciliationResult result) {

    // 1. Process objects that have no DB metadata
    for (String storageKey : result.orphanCandidates()) {

        // Final check: has metadata appeared since comparison?
        if (fileMetadataRepository.existsByStorageKey(storageKey)) {
            log.info(
                "Skipping orphan cleanup; metadata now exists: {}",
                storageKey
            );
            continue;
        }

        deleteFromMinio(storageKey);
    }

    // 2. Process deleted/failed objects
    for (String storageKey : result.cleanupCandidates()) {

        // Fetch the latest database state
        var currentMetadata =
            fileMetadataRepository.findByStorageKey(storageKey);

        if (currentMetadata.isEmpty()) {
            // Let the next reconciliation classify it as an orphan.
            continue;
        }

        StorageObjectMetadata metadata = currentMetadata.get();

        boolean deleted = Boolean.TRUE.equals(metadata.getIsDeleted());
        boolean failed = metadata.getUploadStatus() == UploadStatus.FAILED;

        // Do not delete if the file is no longer eligible
        if (!deleted && !failed) {
            log.info(
                "Skipping cleanup; file is no longer eligible: {}",
                storageKey
            );
            continue;
        }

        deleteFromMinio(storageKey);
    }
}

    private void deleteFromMinio(String storageKey) {
        try {
            minioService.deleteFile(storageKey);

        log.info(
            "Successfully reconciled MinIO object: {}",
            storageKey
        );

        } catch (Exception e) {
            log.error(
                "MinIO cleanup failed. Will retry during next reconciliation: {}",
                storageKey,
                e
            );
        }
    }

    public void reconcile() {

    log.info("Starting storage reconciliation");

    // PART A: MinIO -> PostgreSQL comparison
    String cursor = null;

    do {
        OrphanReconciliationResult result = comparePage(cursor);

        // Delete eligible orphaned/deleted/failed objects
        deleteEligibleObjects(result);

        // Continue to the next MinIO page
        cursor = result.nextCursor();

    } while (cursor != null);


    // PART B: PostgreSQL -> MinIO comparison
    int pageNumber = 0;

    while (true) {

        MissingObjectCheckResult result =
            detectMissingObjects(pageNumber);

        if (!result.missingObjects().isEmpty()) {
            log.error(
                "Found {} completed files missing from MinIO",
                result.missingObjects().size()
            );
        }

        if (!result.hasNext()) {
            break;
        }

        pageNumber++;
    }

    log.info("Storage reconciliation completed");
   }
}
