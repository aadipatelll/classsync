package com.classsync.course;

import static org.assertj.core.api.Assertions.assertThat;

import com.classsync.course.CourseRepository.OverlappingPair;
import com.classsync.support.IntegrationTest;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

class ConflictQueryIT extends IntegrationTest {

    @Autowired
    CourseRepository courses;

    @ParameterizedTest(name = "{0} {1}-{2} vs {3} {4}-{5}: conflict = {6}")
    @CsvSource({
        "MONDAY, 09:00, 10:00, MONDAY,  09:30, 10:30, true",
        "MONDAY, 09:30, 10:30, MONDAY,  09:00, 10:00, true",
        "MONDAY, 09:00, 12:00, MONDAY,  10:00, 11:00, true",
        "MONDAY, 09:00, 10:00, MONDAY,  09:00, 10:00, true",
        "MONDAY, 09:00, 10:00, MONDAY,  10:00, 11:00, false", // back to back is fine
        "MONDAY, 09:00, 10:00, MONDAY,  11:00, 12:00, false",
        "MONDAY, 09:00, 10:00, TUESDAY, 09:00, 10:00, false",
    })
    void findsAnOverlapExactlyOnce(
            DayOfWeek day1, LocalTime s1, LocalTime e1, DayOfWeek day2, LocalTime s2, LocalTime e2, boolean conflict) {
        long student = newStudent().id();
        save(student, "A", day1, s1, e1);
        save(student, "B", day2, s2, e2);

        assertThat(courses.findOverlaps(student)).hasSize(conflict ? 1 : 0);
    }

    @Test
    void neverMixesStudents() {
        long first = newStudent().id();
        long second = newStudent().id();
        save(first, "A", DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0));
        save(second, "A", DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0));

        assertThat(courses.findOverlaps(first)).isEmpty();
    }

    /** Compares the SQL with a simple check of every pair, on random schedules nobody thought to write by hand. */
    @Test
    void agreesWithBruteForceOnRandomSchedules() {
        Random random = new Random(42); // fixed seed, so a failure can be reproduced
        for (int round = 0; round < 20; round++) {
            long student = newStudent().id();
            List<Course> all = new ArrayList<>();
            for (int i = 0; i < 25; i++) {
                LocalTime start = LocalTime.of(8 + random.nextInt(10), random.nextInt(4) * 15);
                LocalTime end = start.plusMinutes(15L * (1 + random.nextInt(8)));
                all.add(save(student, "C" + i, DayOfWeek.of(1 + random.nextInt(3)), start, end));
            }

            Set<String> expected = new TreeSet<>();
            for (Course a : all) {
                for (Course b : all) {
                    if (a.getId() < b.getId()
                            && a.getDay() == b.getDay()
                            && a.getStartTime().isBefore(b.getEndTime())
                            && b.getStartTime().isBefore(a.getEndTime())) {
                        expected.add(a.getId() + "-" + b.getId());
                    }
                }
            }
            List<String> actual = courses.findOverlaps(student).stream().map(ConflictQueryIT::unordered).toList();

            assertThat(actual).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(expected);
        }
    }

    /** Fails if somebody drops the index or changes the query so that PostgreSQL can no longer use it. */
    @Test
    @Transactional // rolls the bulk data back
    void usesTheIndexOnRealisticData() throws Exception {
        jdbc.execute("""
                INSERT INTO users (email, password_hash, full_name, role, created_at)
                SELECT 'bulk' || n || '@test.dev', 'x', 'Bulk', 'STUDENT', now() FROM generate_series(1, 3000) n
                """);
        jdbc.execute("""
                INSERT INTO courses (student_id, code, title, day, start_time, end_time, version)
                SELECT u.id, 'C' || n, 'Bulk', (ARRAY['MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY'])[1 + n % 5],
                       TIME '08:00' + n * INTERVAL '30 minutes', TIME '09:15' + n * INTERVAL '30 minutes', 0
                FROM users u CROSS JOIN generate_series(1, 20) n WHERE u.full_name = 'Bulk'
                """);
        jdbc.execute("ANALYZE courses");
        Long student = jdbc.queryForObject("SELECT max(student_id) FROM courses", Long.class);

        // Read the SQL from the repository itself, so this test cannot drift from the real query.
        String sql = CourseRepository.class
                .getMethod("findOverlaps", long.class)
                .getAnnotation(Query.class)
                .value()
                .replace(":studentId", student.toString());
        String plan = String.join("\n", jdbc.queryForList("EXPLAIN ANALYZE " + sql, String.class));
        System.out.println(plan);

        assertThat(plan).contains("idx_courses_student_day_start").doesNotContain("Seq Scan");
    }

    private Course save(long student, String code, DayOfWeek day, LocalTime start, LocalTime end) {
        return courses.save(new Course(student, new CourseInput(code, "Course", day, start, end, null)));
    }

    private static String unordered(OverlappingPair pair) {
        return Math.min(pair.getFirstId(), pair.getSecondId()) + "-" + Math.max(pair.getFirstId(), pair.getSecondId());
    }
}
