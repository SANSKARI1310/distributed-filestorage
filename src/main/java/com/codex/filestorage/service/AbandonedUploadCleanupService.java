package com.codex.filestorage.service;

import java.time.OffsetDateTime;

import org.springframework.context.ApplicationEventPublisher;
import java.util.List;
import com.codex.filestorage.entity.FileMetaData;
import com.codex.filestorage.entity.UploadStatus;
import com.codex.filestorage.event.FileEventDelete;
import com.codex.filestorage.repository.StorageUsageRepository;

import lombok.RequiredArgsConstructor;

import com.codex.filestorage.repository.FileMetadataRepository;
import org.springframework.transaction.annotation.Transactional;

@RequiredArgsConstructor
public class AbandonedUploadCleanupService {
    private final FileMetadataRepository fileMetaDataRepository;
    private final StorageUsageRepository storageUsageRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public int cleanupBatch() {

        OffsetDateTime cutoff = OffsetDateTime.now().minusMinutes(30);

        List<FileMetaData> abandonedUploads =
            fileMetaDataRepository
                .findTop100ByUploadStatusAndIsDeletedFalseAndCreatedAtBeforeOrderByCreatedAtAsc(
                    UploadStatus.PENDING,
                    cutoff
                );

        int cleanedCount = 0;

        for (FileMetaData metadata : abandonedUploads) {

            int updated = fileMetaDataRepository.markUploadFailed(
                metadata.getId(),
                UploadStatus.PENDING,
                UploadStatus.FAILED,
                cutoff
            );

            if (updated == 0) {
                continue;
            }

            storageUsageRepository.decrementUsage(
                metadata.getOrganizationId().getId(),
                metadata.getFileSize()
            );

            eventPublisher.publishEvent(
                new FileEventDelete(metadata.getStorageKey())
            );

            cleanedCount++;
        }

        return cleanedCount;
    }
}
