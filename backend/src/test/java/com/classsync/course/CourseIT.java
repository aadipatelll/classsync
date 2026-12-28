package com.classsync.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.classsync.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.DayOfWeek;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

class CourseIT extends IntegrationTest {

    @Autowired
    CourseRepository courses;

    @Autowired
    PlatformTransactionManager transactions;

    @Test
    void scheduleListsCoursesInWeekOrderWithConflicts() throws Exception {
        Account student = newStudent();
        long late = addCourse(student, "B", "MONDAY", "10:00", "11:00").get("id").asLong();
        addCourse(student, "C", "TUESDAY", "08:00", "09:00");
        long early = addCourse(student, "A", "MONDAY", "09:00", "10:30").get("id").asLong();

        JsonNode schedule = schedule(student);

        assertThat(schedule.get("courses").findValuesAsText("code")).containsExactly("A", "B", "C");
        assertThat(schedule.get("conflicts")).hasSize(1);
        JsonNode conflict = schedule.get("conflicts").get(0);
        assertThat(conflict.get("firstCourseId").asLong()).isEqualTo(early);
        assertThat(conflict.get("secondCourseId").asLong()).isEqualTo(late);
        assertThat(conflict.get("overlapStart").asText()).isEqualTo("10:00");
        assertThat(conflict.get("overlapEnd").asText()).isEqualTo("10:30");
    }

    @Test
    void theSecondOfTwoEditsGets409AndDoesNotOverwriteTheFirst() throws Exception {
        Account student = newStudent();
        Account admin = newAdmin();
        JsonNode original = addCourse(student, "CS1", "MONDAY", "09:00", "10:00");
        String path = coursesPath(student) + "/" + original.get("id") + "?version=" + original.get("version");

        // Both opened the same version. The admin saves first.
        putAs(admin, path, course("CS1", "Admin title", "MONDAY", "09:00", "10:00")).andExpect(status().isOk());
        putAs(student, path, course("CS1", "Student title", "MONDAY", "09:00", "10:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COURSE_CHANGED"))
                .andExpect(jsonPath("$.message").value("This course was changed, please reload."));
        deleteAs(student, path).andExpect(status().isConflict());

        assertThat(schedule(student).at("/courses/0/title").asText()).isEqualTo("Admin title");
    }

    /**
     * The race the service's own comparison cannot see: another transaction commits after we loaded the row.
     * Only the @Version check in the UPDATE statement catches it, so this fails if @Version is removed.
     */
    @Test
    void versionColumnCatchesACommitBetweenLoadAndSave() {
        long studentId = newStudent().id();
        Course saved = courses.save(new Course(studentId, input("Original")));
        TransactionTemplate outer = new TransactionTemplate(transactions);
        TransactionTemplate inner = new TransactionTemplate(transactions);
        inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(() -> outer.executeWithoutResult(tx -> {
                    Course mine = courses.findById(saved.getId()).orElseThrow();
                    inner.executeWithoutResult(other -> {
                        Course theirs = courses.findById(saved.getId()).orElseThrow();
                        theirs.apply(input("Theirs"));
                    });
                    mine.apply(input("Mine"));
                    courses.saveAndFlush(mine);
                }))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        assertThat(courses.findById(saved.getId()).orElseThrow().getTitle()).isEqualTo("Theirs");
    }

    @Test
    void editingWithTheNewestVersionWorksRepeatedly() throws Exception {
        Account student = newStudent();
        JsonNode course = addCourse(student, "CS1", "MONDAY", "09:00", "10:00");
        for (int i = 0; i < 3; i++) {
            String path = coursesPath(student) + "/" + course.get("id") + "?version=" + course.get("version");
            course = body(putAs(student, path, course("CS1", "Title " + i, "MONDAY", "09:00", "10:00"))
                    .andExpect(status().isOk()));
        }
        deleteAs(student, coursesPath(student) + "/" + course.get("id") + "?version=" + course.get("version"))
                .andExpect(status().isNoContent());
        assertThat(schedule(student).get("courses")).isEmpty();
    }

    @Test
    void rejectsInvalidInputWithFieldErrors() throws Exception {
        Account student = newStudent();
        postAs(student, coursesPath(student), course("", "Title", "MONDAY", "10:00", "09:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItems("code", "endTime")));
        postAs(student, coursesPath(student), course("CS1", "Title", "MONDAY", "9am", "10:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("startTime"));
        postAs(student, coursesPath(student), "{not json")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
    }

    @Test
    void rejectsADuplicateMeeting() throws Exception {
        Account student = newStudent();
        addCourse(student, "CS1", "MONDAY", "09:00", "10:00");
        postAs(student, coursesPath(student), course("cs1", "Again", "MONDAY", "09:00", "11:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_COURSE"));
    }

    @Test
    void checksAPossibleCourseWithoutSavingIt() throws Exception {
        Account student = newStudent();
        addCourse(student, "CS1", "TUESDAY", "13:00", "14:00");
        addCourse(student, "CS2", "THURSDAY", "12:30", "13:30");

        String request = meetings(
                course("CMPE 472", "Health AI", "TUESDAY", "12:30", "13:30"), // overlaps CS1
                course("CMPE 472", "Health AI", "THURSDAY", "11:30", "12:30")); // ends as CS2 starts
        JsonNode checks = body(postAs(student, "/api/students/" + student.id() + "/conflict-check", request)
                .andExpect(status().isOk()));

        assertThat(checks.at("/0/conflicts").findValuesAsText("code")).containsExactly("CS1");
        assertThat(checks.at("/1/conflicts")).isEmpty();
        assertThat(schedule(student).get("courses")).hasSize(2);
    }

    @Test
    void addsAllMeetingsOrNone() throws Exception {
        Account student = newStudent();
        String batch = coursesPath(student) + "/batch";
        String tuesday = course("CMPE 472", "Health AI", "TUESDAY", "12:30", "13:30");
        String friday = course("CMPE 472", "Health AI", "FRIDAY", "13:30", "14:30");
        assertThat(schedule(student).get("courses")).isEmpty(); // fills the cache, which the batch must clear

        postAs(student, batch, meetings(friday)).andExpect(status().isCreated());
        postAs(student, batch, meetings(tuesday, friday))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_COURSE"));
        assertThat(schedule(student).get("courses").findValuesAsText("day")).containsExactly("FRIDAY");

        postAs(student, batch, meetings()).andExpect(status().isBadRequest());
        postAs(student, batch, meetings(course("X", "X", "MONDAY", "10:00", "09:00")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("meetings[0].endTime"));
    }

    private static String meetings(String... courses) {
        return "{\"meetings\": [" + String.join(",", courses) + "]}";
    }

    private static CourseInput input(String title) {
        return new CourseInput("CS1", title, DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0), null);
    }
}
