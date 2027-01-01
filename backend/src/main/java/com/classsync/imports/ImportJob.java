package com.classsync.imports;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "import_jobs")
public class ImportJob {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private Long studentId;
    private Long submittedBy;
    private String filename;

    @Enumerated(EnumType.STRING)
    private ImportStatus status = ImportStatus.QUEUED;

    private String payload;
    private int importedRows;
    private String message;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<RowError> errors = List.of();

    private Instant createdAt = Instant.now();
    private Instant startedAt;
    private Instant finishedAt;

    protected ImportJob() {} // for JPA

    public ImportJob(Long studentId, Long submittedBy, String filename, String payload) {
        this.studentId = studentId;
        this.submittedBy = submittedBy;
        this.filename = filename;
        this.payload = payload;
    }

    public void complete(int importedRows) {
        this.importedRows = importedRows;
        finish(ImportStatus.DONE, importedRows == 1 ? "Imported 1 course." : "Imported " + importedRows + " courses.");
    }

    public void fail(String message, List<RowError> errors) {
        this.errors = errors;
        finish(ImportStatus.FAILED, message);
    }

    private void finish(ImportStatus status, String message) {
        this.status = status;
        this.message = message;
        this.finishedAt = Instant.now();
        this.payload = null; // no longer needed, and it is the student's data
    }

    public boolean isRunning() {
        return status == ImportStatus.RUNNING;
    }

    public UUID getId() {
        return id;
    }

    public Long getStudentId() {
        return studentId;
    }

    public String getPayload() {
        return payload;
    }
}
