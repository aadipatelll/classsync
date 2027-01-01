package com.classsync.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.classsync.config.ClassSyncProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;

/** A Redis outage must slow the app down, not break it. */
class ScheduleCacheTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final ScheduleCache cache = new ScheduleCache(
            redis,
            new ObjectMapper(),
            new ClassSyncProperties(null, null, new ClassSyncProperties.ScheduleCache(Duration.ofMinutes(1)), null, null),
            registry);

    @Test
    void treatsAnOutageAsACacheMiss() {
        RedisConnectionFailureException outage = new RedisConnectionFailureException("down");
        when(redis.opsForValue()).thenThrow(outage);
        when(redis.delete(anyString())).thenThrow(outage);

        assertThat(cache.get(1, 0)).isEmpty();
        assertThat(registry.get("classsync.schedule.cache.lookups").tag("result", "error").counter().count())
                .isEqualTo(1);
        assertThatCode(() -> {
                    cache.put(1, new VersionedSchedule(0, new ScheduleResponse(1L, "A", List.of(), List.of())));
                    cache.onScheduleChanged(new ScheduleChangedEvent(1));
                })
                .doesNotThrowAnyException();
    }
}
