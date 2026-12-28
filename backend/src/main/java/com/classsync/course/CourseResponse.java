package com.classsync.course;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.DayOfWeek;
import java.time.LocalTime;

public record CourseResponse(
        Long id,
        String code,
        String title,
        DayOfWeek day,
        @JsonFormat(pattern = "HH:mm") LocalTime startTime,
        @JsonFormat(pattern = "HH:mm") LocalTime endTime,
        String location,
        Long version) {

    public static CourseResponse from(Course course) {
        return new CourseResponse(
                course.getId(),
                course.getCode(),
                course.getTitle(),
                course.getDay(),
                course.getStartTime(),
                course.getEndTime(),
                course.getLocation(),
                course.getVersion());
    }
}
