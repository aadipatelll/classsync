package com.classsync.common;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.classsync.support.IntegrationTest;
import org.junit.jupiter.api.Test;

/** Health, API docs, request IDs and the shared error format. */
class PlatformIT extends IntegrationTest {

    @Test
    void healthIsPublicButOtherActuatorEndpointsAreNot() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        getAs(newAdmin(), "/actuator/env").andExpect(status().isNotFound());
    }

    @Test
    void apiDocsDescribeTheEndpoints() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/students/{studentId}/schedule'].get").exists())
                .andExpect(jsonPath("$.components.securitySchemes.bearer").exists());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    void everyResponseHasARequestIdThatAlsoAppearsInErrors() throws Exception {
        mvc.perform(get("/api/admin/students").header("X-Request-ID", "abc-123"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Request-ID", "abc-123"))
                .andExpect(jsonPath("$.requestId").value("abc-123"));
        mvc.perform(get("/actuator/health").header("X-Request-ID", "not a safe id"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-ID", matchesPattern("[0-9a-f-]{36}")));
    }

    @Test
    void aHeaderWithControlCharactersIsABadRequestNotAServerError() throws Exception {
        mvc.perform(get("/actuator/health").header("X-Request-ID", "line one\nfake log line"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-Request-ID", matchesPattern("[0-9a-f-]{36}")));
    }

    @Test
    void unknownPathsUseTheSameErrorFormat() throws Exception {
        getAs(newStudent(), "/api/nope")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/api/nope"))
                .andExpect(jsonPath("$.requestId").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors").isArray());
    }
}
