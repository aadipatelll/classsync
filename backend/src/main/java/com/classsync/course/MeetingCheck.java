package com.classsync.course;

import java.util.List;

/** One requested meeting and the saved courses it would overlap. */
public record MeetingCheck(CourseInput meeting, List<CourseResponse> conflicts) {}
