package com.classsync.support;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.classsync.auth.JwtService;
import com.classsync.user.Role;
import com.classsync.user.User;
import com.classsync.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Base for tests that use the whole app with real PostgreSQL and Redis. All subclasses share one Spring context,
 * so the containers start once. Tests stay independent because each one creates its own students.
 */
@SpringBootTest(properties = "classsync.jwt.secret=integration-test-signing-key-0123456789")
@AutoConfigureMockMvc
@AutoConfigureObservability // tests turn metrics export off by default
@Import(ContainersConfig.class)
public abstract class IntegrationTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper json;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    private UserRepository users;

    @Autowired
    private JwtService jwt;

    /** A logged-in user. */
    public record Account(long id, String email, String token) {}

    protected Account newStudent() {
        return newAccount("Test Student", Role.STUDENT);
    }

    protected Account newAdmin() {
        return newAccount("Test Admin", Role.ADMIN);
    }

    protected Account newAccount(String fullName, Role role) {
        String email = UUID.randomUUID() + "@test.dev";
        User user = users.save(new User(email, "not-a-real-hash", fullName, role));
        return new Account(user.getId(), email, jwt.createToken(user));
    }

    protected ResultActions getAs(Account who, String path) throws Exception {
        return mvc.perform(as(who, get(path)));
    }

    protected ResultActions postAs(Account who, String path, String body) throws Exception {
        return mvc.perform(as(who, post(path)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected ResultActions putAs(Account who, String path, String body) throws Exception {
        return mvc.perform(as(who, put(path)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected ResultActions deleteAs(Account who, String path) throws Exception {
        return mvc.perform(as(who, delete(path)));
    }

    protected ResultActions uploadAs(Account who, long studentId, String csv) throws Exception {
        MockMultipartFile file =
                new MockMultipartFile("file", "courses.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        return mvc.perform(multipart("/api/students/" + studentId + "/imports")
                .file(file)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + who.token()));
    }

    protected JsonNode addCourse(Account student, String code, String day, String start, String end) throws Exception {
        return body(postAs(student, coursesPath(student), course(code, "Title of " + code, day, start, end))
                .andExpect(status().isCreated()));
    }

    protected JsonNode schedule(Account student) throws Exception {
        return body(getAs(student, "/api/students/" + student.id() + "/schedule").andExpect(status().isOk()));
    }

    protected JsonNode waitForImport(Account student, String jobId) {
        String path = "/api/students/" + student.id() + "/imports/" + jobId;
        return await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(50)).until(
                () -> body(getAs(student, path).andExpect(status().isOk())),
                job -> job.get("status").asText().matches("DONE|FAILED"));
    }

    protected JsonNode body(ResultActions result) throws Exception {
        MvcResult mvcResult = result.andReturn();
        return json.readTree(mvcResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    protected static String coursesPath(Account student) {
        return "/api/students/" + student.id() + "/courses";
    }

    protected static String course(String code, String title, String day, String start, String end) {
        return """
                {"code": "%s", "title": "%s", "day": "%s", "startTime": "%s", "endTime": "%s", "location": "Room 1"}
                """.formatted(code, title, day, start, end);
    }

    private static MockHttpServletRequestBuilder as(Account who, MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + who.token());
    }
}
