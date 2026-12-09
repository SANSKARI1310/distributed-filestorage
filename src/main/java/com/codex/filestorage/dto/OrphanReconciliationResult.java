package com.codex.filestorage.dto;

import java.util.List;
public record OrphanReconciliationResult
(
    List<String> orphanCandidates,
    List<String> cleanupCandidates,
    List<String> validObjects,
    String nextCursor
) {
    
}
