package com.codex.filestorage.repository;

import java.time.OffsetDateTime;
import com.codex.filestorage.entity.UploadStatus;
public interface StorageObjectMetadata {
    String getStorageKey();
    UploadStatus getUploadStatus();
    Boolean getIsDeleted();
    OffsetDateTime getCreatedAt();
} 


