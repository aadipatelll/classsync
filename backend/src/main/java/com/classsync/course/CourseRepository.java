package com.classsync.course;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CourseRepository extends JpaRepository<Course, Long> {

    /** Always look up by owner too, so a course ID from another student is simply "not found". */
    Optional<Course> findByIdAndStudentId(Long id, Long studentId);

    List<Course> findByStudentId(Long studentId);

    /**
     * Finds each overlapping pair once. "a" is the course that starts first, so the two overlap exactly
     * when "b" starts before "a" ends. The ID breaks ties when both start at the same time.
     * idx_courses_student_day_start finds the student's rows without scanning the table, and its remaining columns
     * match the join (equal day, then a range of start_time). See the README for measured query plans.
     */
    @Query(value = """
            SELECT a.id AS "firstId", b.id AS "secondId"
            FROM courses a
            JOIN courses b
              ON b.student_id = a.student_id
             AND b.day = a.day
             AND b.start_time >= a.start_time
             AND b.start_time < a.end_time
             AND (b.start_time > a.start_time OR b.id > a.id)
            WHERE a.student_id = :studentId
            ORDER BY a.id, b.id
            """, nativeQuery = true)
    List<OverlappingPair> findOverlaps(long studentId);

    /** Saved courses that a possible meeting would overlap. Touching ends (10:00 and 10:00) do not count. */
    @Query("""
            SELECT c FROM Course c
            WHERE c.studentId = :studentId AND c.day = :day AND c.startTime < :end AND c.endTime > :start
            ORDER BY c.startTime, c.id
            """)
    List<Course> findOverlapping(long studentId, DayOfWeek day, LocalTime start, LocalTime end);

    interface OverlappingPair {
        Long getFirstId();

        Long getSecondId();
    }
}
