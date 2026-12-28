package com.classsync.course;

import com.classsync.common.TextCleaner;
import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Locale;

/**
 * The fields of a course that a person can set. Used by the REST API and by the CSV import,
 * so both paths clean and validate data with exactly the same rules.
 */
@EndAfterStart
public record CourseInput(
        @NotBlank(message = "is required") @Size(max = 20, message = "must be at most 20 characters") String code,
        @NotBlank(message = "is required") @Size(max = 200, message = "must be at most 200 characters") String title,
        @NotNull(message = "is required") DayOfWeek day,
        @NotNull(message = "is required") @JsonFormat(pattern = "HH:mm") LocalTime startTime,
        @NotNull(message = "is required") @JsonFormat(pattern = "HH:mm") LocalTime endTime,
        @Size(max = 100, message = "must be at most 100 characters") String location) {

    public CourseInput {
        code = code == null ? null : TextCleaner.clean(code).toUpperCase(Locale.ROOT);
        title = TextCleaner.clean(title);
        location = TextCleaner.clean(location);
        if (location != null && location.isEmpty()) {
            location = null;
        }
    }
}
