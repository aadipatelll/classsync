package com.classsync.imports;

import com.classsync.imports.ImportDtos.ImportDetails;
import com.classsync.imports.ImportDtos.ImportSummary;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ImportJobRepository extends JpaRepository<ImportJob, UUID> {

    /** Selects only what the client needs. Loading the entity would read the whole CSV on every poll. */
    @Query("""
            SELECT new com.classsync.imports.ImportDtos$ImportDetails(
                j.id, j.filename, j.status, j.importedRows, j.message, j.errors, j.createdAt, j.finishedAt)
            FROM ImportJob j
            WHERE j.id = :jobId AND j.studentId = :studentId
            """)
    Optional<ImportDetails> findDetails(UUID jobId, long studentId);

    /** Joins the names in one query instead of loading a user per row (the N+1 problem). */
    @Query(value = """
            SELECT new com.classsync.imports.ImportDtos$ImportSummary(
                j.id, j.studentId, s.fullName, u.email, j.filename, j.status, j.importedRows, j.message,
                j.createdAt, j.finishedAt)
            FROM ImportJob j
            JOIN User s ON s.id = j.studentId
            JOIN User u ON u.id = j.submittedBy
            WHERE :status IS NULL OR j.status = :status
            ORDER BY j.createdAt DESC, j.id
            """, countQuery = "SELECT COUNT(j) FROM ImportJob j WHERE :status IS NULL OR j.status = :status")
    Page<ImportSummary> findHistory(ImportStatus status, Pageable pageable);

    /** Returns 1 for the single caller that wins the job and 0 for everyone else. */
    @Modifying
    @Query("""
            UPDATE ImportJob j SET j.status = com.classsync.imports.ImportStatus.RUNNING, j.startedAt = :now
            WHERE j.id = :jobId AND j.status = com.classsync.imports.ImportStatus.QUEUED
            """)
    int claim(UUID jobId, Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM ImportJob j WHERE j.id = :jobId")
    Optional<ImportJob> findByIdForUpdate(UUID jobId);

    /**
     * Requeues jobs whose worker is gone. A live worker holds a lock on its row, and SKIP LOCKED passes over those,
     * so this is safe while other replicas are importing.
     */
    @Modifying
    @Query(value = """
            UPDATE import_jobs SET status = 'QUEUED', started_at = NULL
            WHERE id IN (
                SELECT id FROM import_jobs
                WHERE status = 'RUNNING' AND started_at < :startedBefore
                FOR UPDATE SKIP LOCKED)
            """, nativeQuery = true)
    int requeueInterrupted(Instant startedBefore);

    @Query("""
            SELECT j.id FROM ImportJob j
            WHERE j.status = com.classsync.imports.ImportStatus.QUEUED AND j.createdAt < :createdBefore
            ORDER BY j.createdAt
            """)
    List<UUID> findQueued(Instant createdBefore);
}
