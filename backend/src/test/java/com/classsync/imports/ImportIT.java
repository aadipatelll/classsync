package com.classsync.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.classsync.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Connection;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

class ImportIT extends IntegrationTest {

    private static final String HEADER = "code,title,day,start_time,end_time,location\n";
    private static final String THREE_COURSES = HEADER
            + "CS1,Intro,MON,09:00,10:00,Hall A\nMA1,Maths,TUE,09:00,10:00,\nPH1,Physics,WED,09:00,10:00,\n";

    @Autowired
    ThreadPoolTaskExecutor importExecutor;

    @Autowired
    ImportDispatcher dispatcher;

    @Autowired
    DataSource dataSource;

    @Autowired
    MeterRegistry registry;

    @Test
    void importsAValidFile() throws Exception {
        Account student = newStudent();

        JsonNode job = importFile(student, THREE_COURSES);

        assertThat(job.get("status").asText()).isEqualTo("DONE");
        assertThat(job.get("importedRows").asInt()).isEqualTo(3);
        assertThat(schedule(student).get("courses").findValuesAsText("code")).containsExactly("CS1", "MA1", "PH1");
    }

    /** With both workers blocked, the upload still answers at once and the job waits its turn. */
    @Test
    void uploadReturnsBeforeTheWorkIsDone() throws Exception {
        Account student = newStudent();
        CountDownLatch release = new CountDownLatch(1);
        String jobId;
        try {
            for (int i = 0; i < importExecutor.getMaxPoolSize(); i++) {
                importExecutor.execute(() -> {
                    try {
                        release.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            jobId = body(uploadAs(student, student.id(), THREE_COURSES)
                            .andExpect(status().isAccepted())
                            .andExpect(jsonPath("$.status").value("QUEUED")))
                    .get("jobId").asText();
            getAs(student, "/api/students/" + student.id() + "/imports/" + jobId)
                    .andExpect(jsonPath("$.status").value("QUEUED"));
            assertThat(schedule(student).get("courses")).isEmpty();
        } finally {
            release.countDown();
        }
        assertThat(waitForImport(student, jobId).get("status").asText()).isEqualTo("DONE");
    }

    @Test
    void aBadRowRejectsTheWholeFileAndReportsEveryProblem() throws Exception {
        Account student = newStudent();
        addCourse(student, "OLD1", "FRIDAY", "09:00", "10:00");

        JsonNode job = importFile(student, HEADER
                + "CS1,Intro,MON,09:00,10:00,\n"
                + "CS2,Later,MON,11:00,10:00,\n"
                + "OLD1,Existing,FRI,09:00,10:00,\n");

        assertThat(job.get("status").asText()).isEqualTo("FAILED");
        assertThat(job.get("message").asText()).isEqualTo("2 problems found. Nothing was imported.");
        assertThat(job.at("/errors/0/row").asInt()).isEqualTo(3);
        assertThat(job.at("/errors/0/column").asText()).isEqualTo("end_time");
        assertThat(job.at("/errors/1/row").asInt()).isEqualTo(4);
        assertThat(schedule(student).get("courses").findValuesAsText("code")).containsExactly("OLD1");
    }

    /**
     * Proves the transaction, not just the validation. The file is valid, but the database refuses the third
     * insert after two have already succeeded. Those two must disappear.
     */
    @Test
    void aDatabaseFailureHalfwayRollsBackTheRowsAlreadyInserted() throws Exception {
        Account student = newStudent();
        jdbc.execute("""
                CREATE FUNCTION reject_boom() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.code = 'BOOM' THEN
                        IF (SELECT count(*) FROM courses WHERE student_id = NEW.student_id) <> 2 THEN
                            RAISE EXCEPTION 'expected two rows to be inserted first';
                        END IF;
                        RAISE EXCEPTION 'boom' USING ERRCODE = 'check_violation';
                    END IF;
                    RETURN NEW;
                END $$
                """);
        jdbc.execute("CREATE TRIGGER reject_boom BEFORE INSERT ON courses FOR EACH ROW EXECUTE FUNCTION reject_boom()");
        try {
            JsonNode job = importFile(student, HEADER
                    + "CS1,Intro,MON,09:00,10:00,\nMA1,Maths,TUE,09:00,10:00,\nBOOM,Fails,WED,09:00,10:00,\n");

            assertThat(job.get("status").asText()).isEqualTo("FAILED");
            // This message belongs to the constraint path, so the trigger did see two rows before failing.
            assertThat(job.get("message").asText()).startsWith("The schedule changed during the import.");
        } finally {
            jdbc.execute("DROP TRIGGER reject_boom ON courses");
            jdbc.execute("DROP FUNCTION reject_boom()");
        }
        Integer rows = jdbc.queryForObject(
                "SELECT count(*) FROM courses WHERE student_id = ?", Integer.class, student.id());
        assertThat(rows).isZero();
    }

    @Test
    void aJobInterruptedByACrashRunsAgainAfterRestart() {
        Account student = newStudent();
        UUID jobId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO import_jobs (id, student_id, submitted_by, filename, status, payload, created_at, started_at)
                VALUES (?, ?, ?, 'crash.csv', 'RUNNING', ?, now() - INTERVAL '1 hour', now() - INTERVAL '1 hour')
                """, jobId, student.id(), student.id(), THREE_COURSES);

        dispatcher.recoverAfterRestart();

        assertThat(waitForImport(student, jobId.toString()).get("importedRows").asInt()).isEqualTo(3);
    }

    /** Replicas share one table. A starting pod must not take a job that another pod is still working on. */
    @Test
    void recoveryLeavesAJobAloneWhileAnotherReplicaIsImportingIt() throws Exception {
        Account student = newStudent();
        UUID jobId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO import_jobs (id, student_id, submitted_by, filename, status, payload, created_at, started_at)
                VALUES (?, ?, ?, 'slow.csv', 'RUNNING', ?, now() - INTERVAL '1 hour', now() - INTERVAL '1 hour')
                """, jobId, student.id(), student.id(), THREE_COURSES);

        // A second connection holds the row lock, exactly like a worker in another pod.
        try (Connection otherPod = dataSource.getConnection()) {
            otherPod.setAutoCommit(false);
            try (Statement statement = otherPod.createStatement()) {
                statement.execute("SELECT 1 FROM import_jobs WHERE id = '" + jobId + "' FOR UPDATE");
            }
            dispatcher.recoverAfterRestart();
            assertThat(statusOf(jobId)).isEqualTo("RUNNING");
            otherPod.rollback(); // the other pod dies
        }

        dispatcher.recoverAfterRestart();
        assertThat(waitForImport(student, jobId.toString()).get("status").asText()).isEqualTo("DONE");
    }

    @Test
    void countsImportsByOutcome() throws Exception {
        Account student = newStudent();
        double started = count("classsync.import.jobs.started");
        double succeeded = count("classsync.import.jobs.succeeded");
        double invalid = count("classsync.import.jobs.failed", "reason", "invalid_file");

        importFile(student, THREE_COURSES);
        importFile(student, "wrong header");

        // The job's status is saved just before or after its metric, so allow a moment.
        await().untilAsserted(() -> {
            assertThat(count("classsync.import.jobs.started") - started).isEqualTo(2);
            assertThat(count("classsync.import.jobs.succeeded") - succeeded).isEqualTo(1);
            assertThat(count("classsync.import.jobs.failed", "reason", "invalid_file") - invalid).isEqualTo(1);
        });
    }

    private String statusOf(UUID jobId) {
        return jdbc.queryForObject("SELECT status FROM import_jobs WHERE id = ?", String.class, jobId);
    }

    private double count(String name, String... tags) {
        return registry.get(name).tags(tags).counter().count();
    }

    @Test
    void theStoredFileIsClearedWhenTheJobFinishes() throws Exception {
        Account student = newStudent();
        importFile(student, THREE_COURSES);
        assertThat(jdbc.queryForList("SELECT payload FROM import_jobs WHERE student_id = ?", String.class, student.id()))
                .containsExactly((String) null);
    }

    @Test
    void rejectsEmptyAndBinaryFilesImmediately() throws Exception {
        Account student = newStudent();
        uploadAs(student, student.id(), "").andExpect(status().isBadRequest());
        byte[] binary = {'P', 'K', 3, 4, 0, (byte) 0xFF, (byte) 0xFE};
        mvc.perform(multipart("/api/students/" + student.id() + "/imports")
                        .file(new MockMultipartFile("file", "sheet.csv", "text/csv", binary))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_A_TEXT_FILE"));
    }

    private JsonNode importFile(Account student, String csv) throws Exception {
        JsonNode accepted = body(uploadAs(student, student.id(), csv).andExpect(status().isAccepted()));
        return waitForImport(student, accepted.get("jobId").asText());
    }
}
