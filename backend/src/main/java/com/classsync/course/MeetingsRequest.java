package com.classsync.course;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** All weekly meetings of a course the student is considering. */
public record MeetingsRequest(
        @NotNull(message = "is required") @Size(min = 1, max = 20, message = "must contain 1 to 20 meetings")
                List<@NotNull @Valid CourseInput> meetings) {}
