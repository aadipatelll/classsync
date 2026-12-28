package com.classsync.imports;

import com.classsync.course.Course;
import com.classsync.course.CourseInput;
import java.time.DayOfWeek;
import java.time.LocalTime;

/** What makes two rows duplicates. Mirrors the unique constraint uq_courses_meeting. */
public record MeetingKey(String code, DayOfWeek day, LocalTime startTime) {

    public static MeetingKey of(CourseInput input) {
        return new MeetingKey(input.code(), input.day(), input.startTime());
    }

    public static MeetingKey of(Course course) {
        return new MeetingKey(course.getCode(), course.getDay(), course.getStartTime());
    }
}
