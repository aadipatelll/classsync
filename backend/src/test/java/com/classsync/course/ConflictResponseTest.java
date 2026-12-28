package com.classsync.course;

import static org.assertj.core.api.Assertions.assertThat;

import com.classsync.course.CourseRepository.OverlappingPair;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ConflictResponseTest {

    @ParameterizedTest(name = "{0}-{1} and {2}-{3} overlap from {4} to {5}")
    @CsvSource({
        "09:00, 10:30, 10:00, 11:00, 10:00, 10:30", // partial
        "10:00, 11:00, 09:00, 10:30, 10:00, 10:30", // partial, other order
        "09:00, 12:00, 10:00, 11:00, 10:00, 11:00", // one inside the other
        "09:00, 10:00, 09:00, 10:00, 09:00, 10:00", // identical
        "09:00, 10:01, 10:00, 11:00, 10:00, 10:01", // a single minute
    })
    void overlapRunsFromLaterStartToEarlierEnd(
            LocalTime aStart, LocalTime aEnd, LocalTime bStart, LocalTime bEnd, LocalTime from, LocalTime to) {
        ConflictResponse conflict = ConflictResponse.between(
                course(1, DayOfWeek.MONDAY, aStart, aEnd), course(2, DayOfWeek.MONDAY, bStart, bEnd));

        assertThat(conflict).isEqualTo(new ConflictResponse(1L, 2L, DayOfWeek.MONDAY, from, to));
    }

    @Test
    void sortsConflictsThroughTheWeek() {
        List<CourseResponse> courses = List.of(
                course(1, DayOfWeek.FRIDAY, LocalTime.of(9, 0), LocalTime.of(10, 0)),
                course(2, DayOfWeek.FRIDAY, LocalTime.of(9, 0), LocalTime.of(10, 0)),
                course(3, DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0)),
                course(4, DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0)));

        List<ConflictResponse> conflicts = ConflictResponse.from(List.of(pair(1, 2), pair(3, 4)), courses);

        assertThat(conflicts).extracting(ConflictResponse::day).containsExactly(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
    }

    private static CourseResponse course(long id, DayOfWeek day, LocalTime start, LocalTime end) {
        return new CourseResponse(id, "C" + id, "Course", day, start, end, null, 0L);
    }

    private static OverlappingPair pair(long first, long second) {
        return new OverlappingPair() {
            @Override
            public Long getFirstId() {
                return first;
            }

            @Override
            public Long getSecondId() {
                return second;
            }
        };
    }
}
