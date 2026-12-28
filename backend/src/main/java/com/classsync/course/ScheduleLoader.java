package com.classsync.course;

import com.classsync.common.ApiException;
import com.classsync.user.Role;
import com.classsync.user.User;
import com.classsync.user.UserRepository;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Builds a schedule from PostgreSQL. A separate bean, because @Transactional only works on calls between beans. */
@Component
public class ScheduleLoader {

    private static final Comparator<CourseResponse> WEEK_ORDER = Comparator.comparing(CourseResponse::day)
            .thenComparing(CourseResponse::startTime)
            .thenComparing(CourseResponse::id);

    private final UserRepository users;
    private final CourseRepository courses;

    ScheduleLoader(UserRepository users, CourseRepository courses) {
        this.users = users;
        this.courses = courses;
    }

    /**
     * REPEATABLE READ makes all queries here see one snapshot. Otherwise a commit between them could pair
     * a version with the wrong courses, or return a conflict for a course that is not in the list.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public VersionedSchedule load(long studentId) {
        long version = users.findScheduleVersion(studentId).orElseThrow(() -> ApiException.notFound("Student"));
        User student =
                users.findByIdAndRole(studentId, Role.STUDENT).orElseThrow(() -> ApiException.notFound("Student"));
        List<CourseResponse> courseList = courses.findByStudentId(studentId).stream()
                .map(CourseResponse::from)
                .sorted(WEEK_ORDER)
                .toList();
        List<ConflictResponse> conflicts = ConflictResponse.from(courses.findOverlaps(studentId), courseList);
        return new VersionedSchedule(
                version, new ScheduleResponse(studentId, student.getFullName(), courseList, conflicts));
    }
}
