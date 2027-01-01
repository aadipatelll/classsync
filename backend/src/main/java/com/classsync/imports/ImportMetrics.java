package com.classsync.imports;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Import metrics for Prometheus. All counters are created at startup, so they begin at 0. Prometheus cannot see an
 * increase in a counter that first appears with the value 1, and would miss the first failure.
 */
@Component
public class ImportMetrics {

    /** Why an import failed. Only ERROR and CONSTRAINT can be our problem, so alerts ignore INVALID_FILE. */
    public enum FailureReason {
        INVALID_FILE,
        CONSTRAINT,
        ERROR
    }

    private final MeterRegistry registry;
    private final Counter started;
    private final Counter succeeded;
    private final Map<FailureReason, Counter> failed = new EnumMap<>(FailureReason.class);
    private final Timer duration;

    public ImportMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.started = Counter.builder("classsync.import.jobs.started")
                .description("Import jobs picked up by a worker")
                .register(registry);
        this.succeeded = Counter.builder("classsync.import.jobs.succeeded")
                .description("Import jobs that saved their courses")
                .register(registry);
        for (FailureReason reason : FailureReason.values()) {
            failed.put(
                    reason,
                    Counter.builder("classsync.import.jobs.failed")
                            .description("Import jobs that saved nothing")
                            .tag("reason", reason.name().toLowerCase(Locale.ROOT))
                            .register(registry));
        }
        this.duration = Timer.builder("classsync.import.duration")
                .description("Time a worker spends on one import job")
                .publishPercentileHistogram()
                .minimumExpectedValue(Duration.ofMillis(5))
                .maximumExpectedValue(Duration.ofSeconds(30))
                .register(registry);
    }

    public Timer.Sample start() {
        started.increment();
        return Timer.start(registry);
    }

    public void succeeded(Timer.Sample sample) {
        sample.stop(duration);
        succeeded.increment();
    }

    public void failed(Timer.Sample sample, FailureReason reason) {
        sample.stop(duration);
        failed.get(reason).increment();
    }
}
