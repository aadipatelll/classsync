package com.classsync.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.classsync.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class ScheduleCacheIT extends IntegrationTest {

    @Autowired
    ScheduleLoader loader;

    @Autowired
    ScheduleCache cache;

    @Autowired
    StringRedisTemplate redis;

    /** Without this check, the tests below would also pass with no cache at all. */
    @Test
    void repeatedReadsComeFromRedis() throws Exception {
        Account student = newStudent();
        addCourse(student, "CS1", "MONDAY", "09:00", "10:00");
        schedule(student);

        // Change the row behind the application's back. Only a cached answer still has the old title.
        jdbc.update("UPDATE courses SET title = 'Changed in SQL' WHERE student_id = ?", student.id());

        assertThat(titleOf(schedule(student))).isEqualTo("Title of CS1");
    }

    @Test
    void everyKindOfChangeIsVisibleOnTheNextRead() throws Exception {
        Account student = newStudent();
        assertThat(schedule(student).get("courses")).isEmpty();

        JsonNode course = addCourse(student, "CS1", "MONDAY", "09:00", "10:00");
        assertThat(redis.hasKey(ScheduleCache.key(student.id()))).as("cleared on change").isFalse();
        assertThat(schedule(student).get("courses")).hasSize(1);

        rename(student, course, "New title");
        assertThat(titleOf(schedule(student))).isEqualTo("New title");

        String jobId = body(uploadAs(student, student.id(), "code,title,day,start_time,end_time\nMA1,Maths,TUE,09:00,10:00"))
                .get("jobId").asText();
        assertThat(waitForImport(student, jobId).get("status").asText()).isEqualTo("DONE");
        JsonNode afterImport = schedule(student).get("courses");
        assertThat(afterImport).hasSize(2);

        JsonNode first = afterImport.get(0);
        deleteAs(student, coursesPath(student) + "/" + first.get("id") + "?version=" + first.get("version"))
                .andExpect(status().isNoContent());
        assertThat(schedule(student).get("courses")).hasSize(1);
    }

    /**
     * The race that "delete the key on write" does not survive: a slow reader loads the old schedule, a writer
     * commits and clears the cache, and then the reader stores its old copy. Forced here step by step.
     */
    @Test
    void anOldCopyWrittenBackAfterAChangeIsNeverReturned() throws Exception {
        Account student = newStudent();
        JsonNode course = addCourse(student, "CS1", "MONDAY", "09:00", "10:00");

        VersionedSchedule loadedBySlowReader = loader.load(student.id());
        rename(student, course, "New title");
        cache.put(student.id(), loadedBySlowReader);

        assertThat(redis.hasKey(ScheduleCache.key(student.id()))).as("the old copy is in Redis").isTrue();
        assertThat(titleOf(schedule(student))).isEqualTo("New title");
    }

    /** The same guarantee under load: after a write returns, no read may show anything older. */
    @Test
    void readsAreNeverStaleWhileManyReadersCompeteWithAWriter() throws Exception {
        Account student = newStudent();
        JsonNode course = addCourse(student, "CS1", "MONDAY", "09:00", "10:00");
        AtomicBoolean writing = new AtomicBoolean(true);
        List<Future<?>> readers = new ArrayList<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            try {
                for (int i = 0; i < 4; i++) {
                    readers.add(pool.submit(() -> {
                        long newestSeen = 0;
                        while (writing.get()) {
                            long version = schedule(student).at("/courses/0/version").asLong();
                            assertThat(version).as("a later read must not go back in time").isGreaterThanOrEqualTo(newestSeen);
                            newestSeen = version;
                        }
                        return null;
                    }));
                }
                for (int i = 0; i < 100; i++) {
                    course = rename(student, course, "Title " + i);
                    assertThat(titleOf(schedule(student))).isEqualTo("Title " + i);
                }
            } finally {
                writing.set(false);
            }
            for (Future<?> reader : readers) {
                reader.get(10, TimeUnit.SECONDS);
            }
        }
    }

    private JsonNode rename(Account student, JsonNode course, String title) throws Exception {
        String path = coursesPath(student) + "/" + course.get("id") + "?version=" + course.get("version");
        return body(putAs(student, path, course("CS1", title, "MONDAY", "09:00", "10:00")).andExpect(status().isOk()));
    }

    private static String titleOf(JsonNode schedule) {
        return schedule.at("/courses/0/title").asText();
    }
}
