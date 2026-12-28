package com.classsync.course;

import com.classsync.common.ApiException;
import com.classsync.user.Role;
import com.classsync.user.UserRepository;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CourseService {

    private final CourseRepository courses;
    private final UserRepository users;
    private final ScheduleLoader loader;
    private final ScheduleCache cache;
    private final ScheduleChanges changes;

    CourseService(
            CourseRepository courses,
            UserRepository users,
            ScheduleLoader loader,
            ScheduleCache cache,
            ScheduleChanges changes) {
        this.courses = courses;
        this.users = users;
        this.loader = loader;
        this.cache = cache;
        this.changes = changes;
    }

    /** Costs one primary-key lookup on a cache hit, instead of three queries including the self-join. */
    public ScheduleResponse getSchedule(long studentId) {
        long version = users.findScheduleVersion(studentId).orElseThrow(() -> ApiException.notFound("Student"));
        return cache.get(studentId, version).orElseGet(() -> {
            VersionedSchedule loaded = loader.load(studentId);
            cache.put(studentId, loaded);
            return loaded.schedule();
        });
    }

    @Transactional
    public CourseResponse create(long studentId, CourseInput input) {
        requireStudent(studentId);
        return save(new Course(studentId, input));
    }

    /** Tries out meetings against the saved schedule without changing anything. */
    @Transactional(readOnly = true)
    public List<MeetingCheck> checkConflicts(long studentId, List<CourseInput> meetings) {
        requireStudent(studentId);
        return meetings.stream()
                .map(meeting -> new MeetingCheck(
                        meeting,
                        courses
                                .findOverlapping(studentId, meeting.day(), meeting.startTime(), meeting.endTime())
                                .stream()
                                .map(CourseResponse::from)
                                .toList()))
                .toList();
    }

    /** One transaction, so a course is never added with only some of its meetings. */
    @Transactional
    public List<CourseResponse> createAll(long studentId, List<CourseInput> meetings) {
        requireStudent(studentId);
        try {
            List<Course> saved = courses.saveAllAndFlush(
                    meetings.stream().map(meeting -> new Course(studentId, meeting)).toList());
            changes.record(studentId);
            return saved.stream().map(CourseResponse::from).toList();
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict(
                    "DUPLICATE_COURSE", "This course is already in the schedule at one of these times. Nothing was added.");
        }
    }

    @Transactional
    public CourseResponse update(long studentId, long courseId, long expectedVersion, CourseInput input) {
        Course course = findAtVersion(studentId, courseId, expectedVersion);
        course.apply(input);
        return save(course);
    }

    @Transactional
    public void delete(long studentId, long courseId, long expectedVersion) {
        courses.delete(findAtVersion(studentId, courseId, expectedVersion));
        courses.flush();
        changes.record(studentId);
    }

    private void requireStudent(long studentId) {
        if (!users.existsByIdAndRole(studentId, Role.STUDENT)) {
            throw ApiException.notFound("Student");
        }
    }

    /**
     * Catches edits made while the user was looking at an old copy. Hibernate cannot do this part, since we have
     * just loaded the newest row. Its @Version check covers the short gap between this comparison and the UPDATE.
     */
    private Course findAtVersion(long studentId, long courseId, long expectedVersion) {
        Course course =
                courses.findByIdAndStudentId(courseId, studentId).orElseThrow(() -> ApiException.notFound("Course"));
        if (course.getVersion() != expectedVersion) {
            throw new ObjectOptimisticLockingFailureException(Course.class, courseId);
        }
        return course;
    }

    private CourseResponse save(Course course) {
        try {
            // Flush now so a constraint or version failure surfaces here rather than at commit.
            Course saved = courses.saveAndFlush(course);
            changes.record(saved.getStudentId());
            return CourseResponse.from(saved);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict(
                    "DUPLICATE_COURSE", "This course already has a meeting on that day at that start time.");
        }
    }
}
