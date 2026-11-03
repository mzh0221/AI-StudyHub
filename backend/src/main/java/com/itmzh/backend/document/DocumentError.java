package com.itmzh.backend.document;

import org.springframework.http.HttpStatus;

public class DocumentError extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public DocumentError(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
    public HttpStatus status() { return status; }
    public String code() { return code; }
}
