package com.codex.filestorage.scheduler;

import org.springframework.scheduling.annotation.Scheduled;
import com.codex.filestorage.service.AbandonedUploadCleanupService;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class AbandonedUploadScheduler {
    private final AbandonedUploadCleanupService cleanupService;

    @Scheduled(fixedDelay = 60000)
    public void cleanupAbandonedUploads() {
        int cleaned = cleanupService.cleanupBatch();

        if (cleaned > 0) {
            System.out.println(
                "Cleaned up " + cleaned + " abandoned uploads"
            );
        }
    }
}
