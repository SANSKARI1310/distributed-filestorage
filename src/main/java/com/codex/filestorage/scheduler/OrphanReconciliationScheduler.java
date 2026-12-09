package com.codex.filestorage.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.codex.filestorage.service.OrphanReconciliationService;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(
    prefix = "app.reconciliation",
    name = "enabled",
    havingValue = "true"
)
public class OrphanReconciliationScheduler {

    private final OrphanReconciliationService reconciliationService;

    @Scheduled(
        fixedDelayString = "${app.reconciliation.fixed-delay-ms:3600000}",
        initialDelayString = "${app.reconciliation.initial-delay-ms:60000}"
    )
    public void runReconciliation() {
        log.info("Starting scheduled storage reconciliation");

        try {
            reconciliationService.reconcile();
        } catch (Exception e) {
            log.error(
                "Storage reconciliation failed. It will retry during the next scheduled run.",
                e
            );
        }
    }
}

