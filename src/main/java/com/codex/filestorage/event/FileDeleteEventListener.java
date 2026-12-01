package com.codex.filestorage.event;

import com.codex.filestorage.service.MinioService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class FileDeleteEventListener {

    private final MinioService minioService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleFileDelete(FileEventDelete event) {
        minioService.deleteFile(event.storageKey());
    }
}
