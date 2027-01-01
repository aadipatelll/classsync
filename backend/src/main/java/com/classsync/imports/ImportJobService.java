package com.classsync.imports;

import com.classsync.common.ApiException;
import com.classsync.common.TextCleaner;
import com.classsync.imports.ImportDtos.ImportDetails;
import com.classsync.user.Role;
import com.classsync.user.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Short transactions that move a job between states. The import itself is in {@link CourseImporter}. */
@Service
public class ImportJobService {

    public record ImportQueuedEvent(UUID jobId) {}

    private static final int MAX_FILENAME = 255;

    private final ImportJobRepository jobs;
    private final UserRepository users;
    private final ApplicationEventPublisher events;

    ImportJobService(ImportJobRepository jobs, UserRepository users, ApplicationEventPublisher events) {
        this.jobs = jobs;
        this.users = users;
        this.events = events;
    }

    @Transactional
    public UUID submit(long studentId, long submittedBy, String filename, String csv) {
        if (!users.existsByIdAndRole(studentId, Role.STUDENT)) {
            throw ApiException.notFound("Student");
        }
        String name = filename == null || filename.isBlank() ? "upload.csv" : TextCleaner.clean(filename);
        name = name.substring(0, Math.min(name.length(), MAX_FILENAME));
        ImportJob job = jobs.save(new ImportJob(studentId, submittedBy, name, csv));
        events.publishEvent(new ImportQueuedEvent(job.getId()));
        return job.getId();
    }

    @Transactional(readOnly = true)
    public ImportDetails getDetails(long studentId, UUID jobId) {
        return jobs.findDetails(jobId, studentId).orElseThrow(() -> ApiException.notFound("Import"));
    }

    @Transactional
    public boolean claim(UUID jobId) {
        return jobs.claim(jobId, Instant.now()) == 1;
    }

    @Transactional
    public void fail(UUID jobId, String message, List<RowError> errors) {
        ImportJob job = jobs.findByIdForUpdate(jobId).orElseThrow();
        if (job.isRunning()) {
            job.fail(message, errors);
        }
    }

    @Transactional
    public int requeueInterrupted(Instant startedBefore) {
        return jobs.requeueInterrupted(startedBefore);
    }

    @Transactional(readOnly = true)
    public List<UUID> findQueued(Instant createdBefore) {
        return jobs.findQueued(createdBefore);
    }
}
