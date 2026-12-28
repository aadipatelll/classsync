package com.classsync.course;

import com.classsync.auth.CanAccessStudent;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/students/{studentId}")
@CanAccessStudent // applies to every method below
@Tag(name = "Schedule")
public class CourseController {

    private final CourseService courses;

    CourseController(CourseService courses) {
        this.courses = courses;
    }

    @GetMapping("/schedule")
    @Operation(summary = "Get the weekly schedule and its time conflicts")
    public ScheduleResponse getSchedule(@PathVariable Long studentId) {
        return courses.getSchedule(studentId);
    }

    @PostMapping("/courses")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a course", description = "Overlapping courses are allowed and reported as conflicts.")
    public CourseResponse create(@PathVariable Long studentId, @Valid @RequestBody CourseInput input) {
        return courses.create(studentId, input);
    }

    @PostMapping("/courses/batch")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add all meetings of a course", description = "Adds every meeting, or none if one fails.")
    public List<CourseResponse> createAll(@PathVariable Long studentId, @Valid @RequestBody MeetingsRequest request) {
        return courses.createAll(studentId, request.meetings());
    }

    @PostMapping("/conflict-check")
    @Operation(summary = "Check whether a course would fit", description = "Saves nothing.")
    public List<MeetingCheck> checkConflicts(
            @PathVariable Long studentId, @Valid @RequestBody MeetingsRequest request) {
        return courses.checkConflicts(studentId, request.meetings());
    }

    @PutMapping("/courses/{courseId}")
    @Operation(
            summary = "Replace a course",
            description = "Send the version you loaded. Returns 409 if the course has changed since then.")
    public CourseResponse update(
            @PathVariable Long studentId,
            @PathVariable Long courseId,
            @RequestParam long version,
            @Valid @RequestBody CourseInput input) {
        return courses.update(studentId, courseId, version, input);
    }

    @DeleteMapping("/courses/{courseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a course", description = "Returns 409 if the course has changed since you loaded it.")
    public void delete(@PathVariable Long studentId, @PathVariable Long courseId, @RequestParam long version) {
        courses.delete(studentId, courseId, version);
    }
}
