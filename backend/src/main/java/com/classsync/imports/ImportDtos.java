package com.classsync.imports;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ImportDtos {

    private ImportDtos() {}

    public record ImportAccepted(UUID jobId, ImportStatus status) {}

    public record ImportDetails(
            UUID id,
            String filename,
            ImportStatus status,
            int importedRows,
            String message,
            List<RowError> errors,
            Instant createdAt,
            Instant finishedAt) {}

    /** A line in the admin history. */
    public record ImportSummary(
            UUID id,
            Long studentId,
            String studentName,
            String submittedBy,
            String filename,
            ImportStatus status,
            int importedRows,
            String message,
            Instant createdAt,
            Instant finishedAt) {}
}
