
package com.codex.filestorage.exception;

public class MinioTransientException extends RuntimeException {

    public MinioTransientException(String message, Throwable cause) {
        super(message, cause);
    }
}
