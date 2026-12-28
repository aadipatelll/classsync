package com.classsync.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.classsync.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

class AccessControlIT extends IntegrationTest {

    private static final String COURSE = course("HACK", "Changed", "MONDAY", "09:00", "10:00");

    @Test
    void aStudentGets403OnEveryEndpointOfAnotherStudent() throws Exception {
        Account owner = newStudent();
        Account other = newStudent();
        JsonNode course = addCourse(owner, "CS1", "MONDAY", "09:00", "10:00");
        String student = "/api/students/" + owner.id();
        String coursePath = student + "/courses/" + course.get("id") + "?version=0";

        getAs(other, student + "/schedule")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        postAs(other, student + "/courses", COURSE).andExpect(status().isForbidden());
        String meetings = "{\"meetings\": [" + COURSE + "]}";
        postAs(other, student + "/courses/batch", meetings).andExpect(status().isForbidden());
        postAs(other, student + "/conflict-check", meetings).andExpect(status().isForbidden());
        putAs(other, coursePath, COURSE).andExpect(status().isForbidden());
        deleteAs(other, coursePath).andExpect(status().isForbidden());
        uploadAs(other, owner.id(), "code\nX").andExpect(status().isForbidden());
        getAs(other, student + "/imports/" + UUID.randomUUID()).andExpect(status().isForbidden());

        assertThat(schedule(owner).at("/courses/0/title").asText()).isEqualTo("Title of CS1");
    }

    /** Putting your own ID in the URL must not give access to somebody else's course or import. */
    @Test
    void anotherStudentsRecordsAreNotFoundUnderYourOwnPath() throws Exception {
        Account owner = newStudent();
        Account other = newStudent();
        JsonNode course = addCourse(owner, "CS1", "MONDAY", "09:00", "10:00");
        String jobId = body(uploadAs(owner, owner.id(), "code\nX")).get("jobId").asText();

        String coursePath = coursesPath(other) + "/" + course.get("id") + "?version=0";
        putAs(other, coursePath, COURSE).andExpect(status().isNotFound());
        deleteAs(other, coursePath).andExpect(status().isNotFound());
        getAs(other, "/api/students/" + other.id() + "/imports/" + jobId).andExpect(status().isNotFound());
    }

    @Test
    void anAdminCanSeeAndEditAnyStudent() throws Exception {
        Account owner = newStudent();
        Account admin = newAdmin();
        getAs(admin, "/api/students/" + owner.id() + "/schedule").andExpect(status().isOk());
        postAs(admin, coursesPath(owner), COURSE).andExpect(status().isCreated());
        getAs(admin, "/api/students/999999999/schedule").andExpect(status().isNotFound());
        postAs(admin, "/api/students/999999999/courses", COURSE).andExpect(status().isNotFound());
    }

    @Test
    void adminListsAreClosedToStudents() throws Exception {
        Account student = newStudent();
        getAs(student, "/api/admin/students").andExpect(status().isForbidden());
        getAs(student, "/api/admin/imports").andExpect(status().isForbidden());
    }

    @Test
    void requestsWithoutAValidTokenGet401() throws Exception {
        Account student = newStudent();
        String path = "/api/students/" + student.id() + "/schedule";
        mvc.perform(get(path)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        // Swap in an admin payload but keep the student's signature.
        String[] parts = student.token().split("\\.");
        String forged = parts[0] + "." + newAdmin().token().split("\\.")[1] + "." + parts[2];
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + forged))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
