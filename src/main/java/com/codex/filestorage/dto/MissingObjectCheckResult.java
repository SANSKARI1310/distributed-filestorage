package com.codex.filestorage.dto;

import java.util.List;
public record MissingObjectCheckResult(
     List<String> missingObjects,
    boolean hasNext
) {
    
}
