package com.classsync.course;

import com.classsync.course.CourseRepository.OverlappingPair;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Two courses that overlap, and the window in which they do. */
public record ConflictResponse(
        Long firstCourseId,
        Long secondCourseId,
        DayOfWeek day,
        @JsonFormat(pattern = "HH:mm") LocalTime overlapStart,
        @JsonFormat(pattern = "HH:mm") LocalTime overlapEnd) {

    /** The overlap runs from the later start to the earlier end. */
    public static ConflictResponse between(CourseResponse a, CourseResponse b) {
        LocalTime start = a.startTime().isAfter(b.startTime()) ? a.startTime() : b.startTime();
        LocalTime end = a.endTime().isBefore(b.endTime()) ? a.endTime() : b.endTime();
        return new ConflictResponse(a.id(), b.id(), a.day(), start, end);
    }

    /** Adds the details to the ID pairs from SQL, ordered through the week. */
    public static List<ConflictResponse> from(List<OverlappingPair> pairs, List<CourseResponse> courses) {
        Map<Long, CourseResponse> byId =
                courses.stream().collect(Collectors.toMap(CourseResponse::id, Function.identity()));
        return pairs.stream()
                .map(pair -> between(byId.get(pair.getFirstId()), byId.get(pair.getSecondId())))
                .sorted(Comparator.comparing(ConflictResponse::day).thenComparing(ConflictResponse::overlapStart))
                .toList();
    }
}
