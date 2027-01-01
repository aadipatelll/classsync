package com.classsync.imports;

import com.classsync.imports.ImportMetrics.FailureReason;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/** Runs one job on a background thread. Not transactional itself, so it can record a failure after a rollback. */
@Component
public class ImportWorker {

    private static final Logger log = LoggerFactory.getLogger(ImportWorker.class);

    private final ImportJobService jobs;
    private final CourseImporter importer;
    private final ImportMetrics metrics;

    ImportWorker(ImportJobService jobs, CourseImporter importer, ImportMetrics metrics) {
        this.jobs = jobs;
        this.importer = importer;
        this.metrics = metrics;
    }

    public void process(UUID jobId) {
        if (!jobs.claim(jobId)) {
            return; // already taken or finished
        }
        Timer.Sample sample = metrics.start();
        try {
            importer.run(jobId);
            metrics.succeeded(sample);
            log.atInfo().addKeyValue("jobId", jobId).log("import finished");
        } catch (ImportRejectedException e) {
            log.atInfo().addKeyValue("jobId", jobId).addKeyValue("errors", e.errors().size()).log("import rejected");
            metrics.failed(sample, FailureReason.INVALID_FILE);
            jobs.fail(jobId, e.getMessage(), e.errors());
        } catch (DataIntegrityViolationException e) {
            // The rows were valid when checked, but a database constraint disagreed at insert time.
            log.atWarn().addKeyValue("jobId", jobId).setCause(e).log("import hit a database constraint");
            metrics.failed(sample, FailureReason.CONSTRAINT);
            jobs.fail(jobId, "The schedule changed during the import. Nothing was imported. Please try again.", List.of());
        } catch (RuntimeException e) {
            log.atError().addKeyValue("jobId", jobId).setCause(e).log("import crashed");
            metrics.failed(sample, FailureReason.ERROR); // before fail(), which also throws if the database is down
            jobs.fail(jobId, "The import failed unexpectedly. Nothing was imported.", List.of());
        }
    }
}
