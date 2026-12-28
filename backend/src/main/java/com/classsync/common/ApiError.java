package com.classsync.common;

import java.time.Instant;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;

/** The one JSON shape used for every error, whichever layer produced it. */
public record ApiError(
        Instant timestamp,
        int status,
        String code,
        String message,
        String path,
        String requestId,
        List<FieldError> fieldErrors) {

    public record FieldError(String field, String message) {}

    public static ApiError of(
            HttpStatusCode status, String code, String message, String path, List<FieldError> fieldErrors) {
        return new ApiError(
                Instant.now(), status.value(), code, message, path, MDC.get(RequestIdFilter.MDC_KEY), fieldErrors);
    }
}
