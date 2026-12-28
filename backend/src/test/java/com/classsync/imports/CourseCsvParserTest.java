package com.classsync.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.classsync.course.CourseInput;
import jakarta.validation.Validation;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CourseCsvParserTest {

    private static final String HEADER = "code,title,day,start_time,end_time,location\n";

    private final CourseCsvParser parser =
            new CourseCsvParser(Validation.buildDefaultValidatorFactory().getValidator());

    @Test
    void readsAndNormalizesValidRows() {
        List<CourseInput> courses = parse(HEADER + " cs101 ,Intro to CS,mon,9:00,10:30,Hall A\nMA200,Algebra,FRIDAY,13:00,14:00,\n");

        assertThat(courses)
                .containsExactly(
                        new CourseInput("CS101", "Intro to CS", DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 30), "Hall A"),
                        new CourseInput("MA200", "Algebra", DayOfWeek.FRIDAY, LocalTime.of(13, 0), LocalTime.of(14, 0), null));
    }

    @Test
    void acceptsExcelByteOrderMarkReorderedColumnsAndNoLocation() {
        List<CourseInput> courses = parse("\uFEFFDay,Code,Title,End_Time,Start_Time\r\nTue,CS1,\"Data, Structures\",11:00,10:00\r\n");

        assertThat(courses).singleElement().satisfies(course -> {
            assertThat(course.title()).isEqualTo("Data, Structures");
            assertThat(course.startTime()).isEqualTo(LocalTime.of(10, 0));
        });
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        ",Intro,MON,09:00,10:00     | code       | is required",
        "CS1,,MON,09:00,10:00       | title      | is required",
        "CS1,Intro,,09:00,10:00     | day        | is required",
        "CS1,Intro,MON,,10:00       | start_time | is required",
        "CS1,Intro,MON,09:00        | end_time   | is required",
        "CS1,Intro,Funday,09:00,10:00 | day      | \"Funday\" is not a day of the week",
        "CS1,Intro,MON,9am,10:00    | start_time | \"9am\" is not a 24-hour time such as 09:30",
        "CS1,Intro,MON,09:00,24:00  | end_time   | \"24:00\" is not a 24-hour time such as 09:30",
        "CS1,Intro,MON,09:75,10:00  | start_time | \"09:75\" is not a 24-hour time such as 09:30",
        "CS1,Intro,MON,10:00,09:00  | end_time   | must be after the start time",
        "CS1,Intro,MON,10:00,10:00  | end_time   | must be after the start time",
    })
    void reportsTheRowAndColumnOfEachProblem(String row, String column, String message) {
        assertThat(errorsIn(HEADER + row)).containsExactly(new RowError(2, column, message));
    }

    @Test
    void reportsAllProblemsAtOnceWithSpreadsheetRowNumbers() {
        List<RowError> errors = errorsIn(HEADER
                + "CS1,Intro,MON,09:00,10:00\n" // row 2 is fine
                + "\n" // row 3 is blank and skipped
                + ",Intro,Funday,09:00,10:00\n" // row 4 has two problems
                + "CS1,Intro,Monday,9:00,11:00\n"); // row 5 repeats row 2, written differently

        assertThat(errors)
                .containsExactly(
                        new RowError(4, "day", "\"Funday\" is not a day of the week"),
                        new RowError(4, "code", "is required"),
                        new RowError(5, null, "Duplicate of row 2."));
    }

    @Test
    void reportsCoursesThatAreAlreadyInTheSchedule() {
        Set<MeetingKey> existing = Set.of(new MeetingKey("CS1", DayOfWeek.MONDAY, LocalTime.of(9, 0)));

        ImportRejectedException e = catchThrowableOfType(
                ImportRejectedException.class, () -> parser.parse(HEADER + "cs1,Intro,MON,09:00,10:00", existing));

        assertThat(e.errors()).containsExactly(new RowError(2, null, "This course is already in the schedule."));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", // nothing at all
        "code,title,day,start_time,end_time,location\n", // header only
        "code,title,start_time,end_time\nCS1,Intro,09:00,10:00", // missing column
        "code,code,title,day,start_time,end_time\n", // repeated column
        "code,title,day,start_time,end_time\n\"CS1,Intro,MON,09:00,10:00", // unclosed quote
    })
    void rejectsAFileThatCannotBeRead(String csv) {
        assertThat(errorsIn(csv)).singleElement().satisfies(error -> assertThat(error.row()).isEqualTo(1));
    }

    @Test
    void limitsTheNumberOfRows() {
        String rows = IntStream.rangeClosed(0, CourseCsvParser.MAX_ROWS)
                .mapToObj(i -> "C" + i + ",Course,MON,09:00,10:00")
                .collect(Collectors.joining("\n"));

        assertThat(errorsIn(HEADER + rows)).singleElement().satisfies(
                error -> assertThat(error.message()).contains("more than 200"));
    }

    private List<CourseInput> parse(String csv) {
        return parser.parse(csv, Set.of());
    }

    private List<RowError> errorsIn(String csv) {
        return catchThrowableOfType(ImportRejectedException.class, () -> parse(csv)).errors();
    }
}
