package com.classsync.imports;

import com.classsync.course.Course;
import com.classsync.course.CourseInput;
import com.classsync.course.CourseRepository;
import com.classsync.course.ScheduleChanges;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class CourseImporter {

    private final ImportJobRepository jobs;
    private final CourseRepository courses;
    private final CourseCsvParser parser;
    private final ScheduleChanges changes;

    CourseImporter(
            ImportJobRepository jobs, CourseRepository courses, CourseCsvParser parser, ScheduleChanges changes) {
        this.jobs = jobs;
        this.courses = courses;
        this.parser = parser;
        this.changes = changes;
    }

    /**
     * All or nothing. The courses, the schedule version and the DONE status commit together, and any exception
     * undoes all three. So a job that is still RUNNING after a crash has written nothing and can safely run again.
     * The row lock lasts as long as the transaction. It tells other replicas that this job is still being worked on,
     * and PostgreSQL releases it by itself if this process dies.
     */
    @Transactional
    public void run(UUID jobId) {
        ImportJob job = jobs.findByIdForUpdate(jobId).orElseThrow();
        if (!job.isRunning()) {
            return; // this worker stalled for so long that another replica took over and finished
        }
        long studentId = job.getStudentId();

        Set<MeetingKey> existing = courses.findByStudentId(studentId).stream()
                .map(MeetingKey::of)
                .collect(Collectors.toSet());
        List<CourseInput> rows = parser.parse(job.getPayload(), existing);

        courses.saveAllAndFlush(rows.stream().map(row -> new Course(studentId, row)).toList());
        changes.record(studentId);
        job.complete(rows.size());
    }
}
