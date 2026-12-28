package com.classsync.imports;

import com.classsync.course.CourseInput;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

/**
 * Turns CSV text into valid courses, or reports every problem at once.
 * Has no database access, so all of its rules can be unit tested quickly.
 */
@Component
public class CourseCsvParser {

    static final int MAX_ROWS = 200;

    private static final List<String> REQUIRED_COLUMNS = List.of("code", "title", "day", "start_time", "end_time");

    /** Accepts 9:00 as well as 09:00, because Excel drops the leading zero. STRICT rejects 24:00 and 9:75. */
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("H:mm", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private static final Map<String, String> COLUMN_BY_PROPERTY =
            Map.of("startTime", "start_time", "endTime", "end_time");

    /** Keep blank lines, so that row numbers match what the user sees in a spreadsheet. */
    private static final CSVFormat FORMAT =
            CSVFormat.DEFAULT.builder().setIgnoreEmptyLines(false).get();

    private final Validator validator;

    public CourseCsvParser(Validator validator) {
        this.validator = validator;
    }

    /**
     * @param existing meetings already in the schedule, which count as duplicates
     * @throws ImportRejectedException with every problem found, if there is at least one
     */
    public List<CourseInput> parse(String csv, Set<MeetingKey> existing) {
        List<CSVRecord> records = readRecords(csv);
        Map<String, Integer> header = readHeader(records);

        List<CourseInput> courses = new ArrayList<>();
        List<RowError> errors = new ArrayList<>();
        Map<MeetingKey, Integer> firstRowByKey = new HashMap<>();

        for (CSVRecord record : records.subList(1, records.size())) {
            if (isBlank(record)) {
                continue;
            }
            int row = Math.toIntExact(record.getRecordNumber());
            List<RowError> rowErrors = new ArrayList<>();
            CourseInput course = readCourse(record, row, header, rowErrors);
            if (rowErrors.isEmpty()) {
                findDuplicate(course, row, existing, firstRowByKey).ifPresent(rowErrors::add);
            }
            if (rowErrors.isEmpty()) {
                courses.add(course);
            }
            errors.addAll(rowErrors);
        }

        if (!errors.isEmpty()) {
            throw new ImportRejectedException(errors);
        }
        if (courses.isEmpty()) {
            throw fileProblem("The file has no courses.");
        }
        return courses;
    }

    private static List<CSVRecord> readRecords(String csv) {
        // Excel starts UTF-8 files with an invisible byte order mark, which would corrupt the first column name.
        String text = csv.startsWith("\uFEFF") ? csv.substring(1) : csv;
        List<CSVRecord> records;
        try (CSVParser parser = CSVParser.parse(new StringReader(text), FORMAT)) {
            records = parser.getRecords();
        } catch (IOException | UncheckedIOException e) {
            throw fileProblem("The file is not valid CSV. Check for an unclosed quote.");
        }
        if (records.isEmpty() || isBlank(records.getFirst())) {
            throw fileProblem("The first row must contain the column names.");
        }
        if (records.stream().skip(1).filter(r -> !isBlank(r)).count() > MAX_ROWS) {
            throw fileProblem("The file has more than " + MAX_ROWS + " courses.");
        }
        return records;
    }

    private static Map<String, Integer> readHeader(List<CSVRecord> records) {
        Map<String, Integer> header = new HashMap<>();
        CSVRecord first = records.getFirst();
        for (int i = 0; i < first.size(); i++) {
            String name = first.get(i).strip().toLowerCase(Locale.ROOT);
            if (!name.isEmpty() && header.putIfAbsent(name, i) != null) {
                throw fileProblem("Column \"" + name + "\" appears twice.");
            }
        }
        List<String> missing =
                REQUIRED_COLUMNS.stream().filter(c -> !header.containsKey(c)).toList();
        if (!missing.isEmpty()) {
            throw fileProblem("Missing columns: " + String.join(", ", missing) + ".");
        }
        return header;
    }

    private CourseInput readCourse(CSVRecord record, int row, Map<String, Integer> header, List<RowError> errors) {
        DayOfWeek day = readDay(cell(record, header, "day"), row, errors);
        LocalTime start = readTime(cell(record, header, "start_time"), "start_time", row, errors);
        LocalTime end = readTime(cell(record, header, "end_time"), "end_time", row, errors);
        CourseInput course = new CourseInput(
                cell(record, header, "code"),
                cell(record, header, "title"),
                day,
                start,
                end,
                cell(record, header, "location"));

        // Same constraints as the REST API. Skip a column that already failed to parse, or a bad time
        // would be reported a second time as "is required".
        Set<String> unreadable = Set.copyOf(errors.stream().map(RowError::column).toList());
        validator.validate(course).stream()
                .map(violation -> new RowError(row, columnOf(violation), violation.getMessage()))
                .filter(error -> !unreadable.contains(error.column()))
                .sorted(Comparator.comparing(RowError::column))
                .forEach(errors::add);
        return course;
    }

    private static Optional<RowError> findDuplicate(
            CourseInput course, int row, Set<MeetingKey> existing, Map<MeetingKey, Integer> firstRowByKey) {
        MeetingKey key = MeetingKey.of(course);
        if (existing.contains(key)) {
            return Optional.of(new RowError(row, null, "This course is already in the schedule."));
        }
        Integer firstRow = firstRowByKey.putIfAbsent(key, row);
        return firstRow == null
                ? Optional.empty()
                : Optional.of(new RowError(row, null, "Duplicate of row " + firstRow + "."));
    }

    /** Accepts full names and three-letter forms, in any case. */
    private static DayOfWeek readDay(String text, int row, List<RowError> errors) {
        if (text.isEmpty()) {
            return null;
        }
        String upper = text.toUpperCase(Locale.ROOT);
        for (DayOfWeek day : DayOfWeek.values()) {
            if (day.name().equals(upper) || day.name().substring(0, 3).equals(upper)) {
                return day;
            }
        }
        errors.add(new RowError(row, "day", "\"" + shorten(text) + "\" is not a day of the week"));
        return null;
    }

    private static LocalTime readTime(String text, String column, int row, List<RowError> errors) {
        if (text.isEmpty()) {
            return null;
        }
        try {
            return LocalTime.parse(text, TIME);
        } catch (DateTimeParseException e) {
            errors.add(new RowError(row, column, "\"" + shorten(text) + "\" is not a 24-hour time such as 09:30"));
            return null;
        }
    }

    private static String cell(CSVRecord record, Map<String, Integer> header, String column) {
        Integer index = header.get(column);
        return index == null || index >= record.size() ? "" : record.get(index).strip();
    }

    private static boolean isBlank(CSVRecord record) {
        return record.stream().allMatch(String::isBlank);
    }

    private static String columnOf(ConstraintViolation<?> violation) {
        String property = violation.getPropertyPath().toString();
        return COLUMN_BY_PROPERTY.getOrDefault(property, property);
    }

    private static String shorten(String text) {
        return text.length() <= 30 ? text : text.substring(0, 30) + "...";
    }

    private static ImportRejectedException fileProblem(String message) {
        return new ImportRejectedException(List.of(new RowError(1, null, message)));
    }
}
