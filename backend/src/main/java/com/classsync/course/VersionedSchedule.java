package com.classsync.course;

/** A schedule plus the users.schedule_version it was read at. This is what Redis stores. */
public record VersionedSchedule(long version, ScheduleResponse schedule) {}
