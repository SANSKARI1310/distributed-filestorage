package com.codex.filestorage.service;

import java.time.ZonedDateTime;

public record MinioObjectInfo
(
     String storageKey,
    ZonedDateTime lastModified
) {
    
}
