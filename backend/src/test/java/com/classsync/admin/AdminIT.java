package com.classsync.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.classsync.support.IntegrationTest;
import com.classsync.user.Role;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class AdminIT extends IntegrationTest {

    @Test
    void pagesThroughStudentsWithoutRepeatsEvenWhenNamesAreEqual() throws Exception {
        Account admin = newAdmin();
        String name = "Same Name " + UUID.randomUUID();
        for (int i = 0; i < 5; i++) {
            newAccount(name, Role.STUDENT);
        }

        Set<Long> seen = new HashSet<>();
        for (int page = 0; page < 3; page++) {
            JsonNode result = body(getOk(admin, "/api/admin/students?size=2&page=" + page + "&search=" + name.toUpperCase()));
            assertThat(result.get("totalItems").asInt()).isEqualTo(5);
            assertThat(result.get("totalPages").asInt()).isEqualTo(3);
            result.get("items").forEach(item -> seen.add(item.get("id").asLong()));
        }
        assertThat(seen).hasSize(5);
    }

    @Test
    void listsImportsNewestFirstWithAStatusFilter() throws Exception {
        Account admin = newAdmin();
        Account student = newStudent();
        String first = upload(student, "code,title,day,start_time,end_time\nCS1,Intro,MON,09:00,10:00");
        String second = upload(student, "wrong header");

        getAs(admin, "/api/admin/imports?size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(second))
                .andExpect(jsonPath("$.items[0].submittedBy").value(student.email()))
                .andExpect(jsonPath("$.items[1].id").value(first));
        getAs(admin, "/api/admin/imports?status=FAILED&size=1")
                .andExpect(jsonPath("$.items[0].id").value(second))
                .andExpect(jsonPath("$.items[0].status").value("FAILED"));
    }

    @Test
    void rejectsBadPagingParameters() throws Exception {
        Account admin = newAdmin();
        getAs(admin, "/api/admin/students?size=101")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"));
        getAs(admin, "/api/admin/students?page=-1").andExpect(status().isBadRequest());
        getAs(admin, "/api/admin/imports?status=NOPE").andExpect(status().isBadRequest());
    }

    private ResultActions getOk(Account who, String path) throws Exception {
        return getAs(who, path).andExpect(status().isOk());
    }

    private String upload(Account student, String csv) throws Exception {
        String jobId = body(uploadAs(student, student.id(), csv)).get("jobId").asText();
        waitForImport(student, jobId);
        return jobId;
    }
}
