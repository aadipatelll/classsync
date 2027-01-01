package com.classsync.course;

import com.classsync.config.ClassSyncProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * One Redis entry per student. An entry only counts if its version equals the current one in PostgreSQL,
 * so an outdated entry is never served, even if clearing it failed or a slow reader wrote it back.
 * Any Redis problem is treated as a cache miss.
 */
@Component
public class ScheduleCache {

    private static final Logger log = LoggerFactory.getLogger(ScheduleCache.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Duration ttl;
    private final Counter hits;
    private final Counter misses;
    private final Counter errors;

    ScheduleCache(
            StringRedisTemplate redis, ObjectMapper json, ClassSyncProperties properties, MeterRegistry registry) {
        this.redis = redis;
        this.json = json;
        this.ttl = properties.scheduleCache().ttl();
        this.hits = lookups(registry, "hit");
        this.misses = lookups(registry, "miss");
        this.errors = lookups(registry, "error");
    }

    public Optional<ScheduleResponse> get(long studentId, long currentVersion) {
        try {
            String value = redis.opsForValue().get(key(studentId));
            if (value == null) {
                misses.increment();
                return Optional.empty();
            }
            VersionedSchedule cached = json.readValue(value, VersionedSchedule.class);
            if (cached.version() != currentVersion) {
                misses.increment(); // outdated, so as useless as no entry
                return Optional.empty();
            }
            hits.increment();
            return Optional.of(cached.schedule());
        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("Could not read the schedule cache, using the database", e);
            errors.increment();
            return Optional.empty();
        }
    }

    public void put(long studentId, VersionedSchedule schedule) {
        try {
            redis.opsForValue().set(key(studentId), json.writeValueAsString(schedule), ttl);
        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("Could not write the schedule cache", e);
        }
    }

    /** After commit: clearing earlier would let another request cache the old rows again before the commit. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onScheduleChanged(ScheduleChangedEvent event) {
        try {
            redis.delete(key(event.studentId()));
        } catch (DataAccessException e) {
            log.warn("Could not clear the schedule cache. The version check still prevents stale reads", e);
        }
    }

    private static Counter lookups(MeterRegistry registry, String result) {
        return Counter.builder("classsync.schedule.cache.lookups")
                .description("Schedule cache lookups by result")
                .tag("result", result)
                .register(registry);
    }

    static String key(long studentId) {
        return "schedule:" + studentId;
    }
}
