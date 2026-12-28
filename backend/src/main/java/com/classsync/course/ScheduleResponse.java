package com.classsync.course;

import java.util.List;

public record ScheduleResponse(
        Long studentId, String studentName, List<CourseResponse> courses, List<ConflictResponse> conflicts) {}
