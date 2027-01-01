package com.classsync.imports;

import com.classsync.config.ClassSyncProperties;
import com.classsync.imports.ImportJobService.ImportQueuedEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Hands jobs to the thread pool. The import_jobs table is the real queue and the pool only holds IDs,
 * so nothing is lost if the pool is full or the app restarts. Handing over a job twice is harmless,
 * because only one worker can claim it.
 */
@Component
public class ImportDispatcher {

    private static final Logger log = LoggerFactory.getLogger(ImportDispatcher.class);
    private static final Duration CLAIM_GRACE_PERIOD = Duration.ofMinutes(1);

    private final ImportJobService jobs;
    private final ImportWorker worker;
    private final ThreadPoolTaskExecutor executor;
    private final Duration sweepInterval;

    ImportDispatcher(
            ImportJobService jobs,
            ImportWorker worker,
            ThreadPoolTaskExecutor importExecutor,
            ClassSyncProperties properties) {
        this.jobs = jobs;
        this.worker = worker;
        this.executor = importExecutor;
        this.sweepInterval = properties.imports().sweepInterval();
    }

    /** After commit, so the job row is visible to the worker's own transaction. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onQueued(ImportQueuedEvent event) {
        dispatch(event.jobId());
    }

    /** Picks up whatever a shutdown or crash left behind, without waiting for the first sweep. */
    @EventListener(ApplicationReadyEvent.class)
    public void recoverAfterRestart() {
        requeueInterrupted();
        jobs.findQueued(Instant.now()).forEach(this::dispatch);
    }

    /** Safety net for jobs that did not fit into the pool's queue, and for jobs of a replica that died. */
    @Scheduled(
            initialDelayString = "${classsync.imports.sweep-interval}",
            fixedDelayString = "${classsync.imports.sweep-interval}")
    public void sweep() {
        requeueInterrupted();
        jobs.findQueued(Instant.now().minus(sweepInterval)).forEach(this::dispatch);
    }

    /** The grace period covers the moment between claiming a job and locking its row. */
    private void requeueInterrupted() {
        int interrupted = jobs.requeueInterrupted(Instant.now().minus(CLAIM_GRACE_PERIOD));
        if (interrupted > 0) {
            log.atWarn().addKeyValue("jobs", interrupted).log("requeued interrupted imports");
        }
    }

    private void dispatch(UUID jobId) {
        try {
            executor.execute(() -> worker.process(jobId));
        } catch (TaskRejectedException e) {
            log.atWarn().addKeyValue("jobId", jobId).log("import queue is full, the job stays QUEUED for the sweeper");
        }
    }
}
