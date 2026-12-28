package com.classsync.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.classsync.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class AuthIT extends IntegrationTest {

    private static final String PASSWORD = "a-test-password";

    @Test
    void signsUpAndLogsInWithAHashedPassword() throws Exception {
        String email = newEmail();
        signup(email, PASSWORD).andExpect(status().isCreated()).andExpect(jsonPath("$.user.role").value("STUDENT"));

        String stored = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, email);
        assertThat(stored).startsWith("$2a$10$").doesNotContain(PASSWORD);

        login(email.toUpperCase(), PASSWORD, "10.0.0.1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void givesTheSameAnswerForAWrongPasswordAndAnUnknownEmail() throws Exception {
        String email = newEmail();
        signup(email, PASSWORD);
        for (String tried : new String[] {email, newEmail()}) {
            login(tried, "wrong-password", "10.0.0.2")
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
        }
    }

    @Test
    void ignoresARoleSentAtSignup() throws Exception {
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email": "%s", "password": "%s", "fullName": "Mallory", "role": "ADMIN"}
                        """.formatted(newEmail(), PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value("STUDENT"));
    }

    @Test
    void validatesSignup() throws Exception {
        String email = newEmail();
        signup(email, PASSWORD).andExpect(status().isCreated());
        signup(email, PASSWORD).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
        signup("not-an-email", PASSWORD).andExpect(jsonPath("$.fieldErrors[0].field").value("email"));
        signup(newEmail(), "short").andExpect(jsonPath("$.fieldErrors[0].field").value("password"));
        // 40 characters, but 80 bytes in UTF-8, which is more than BCrypt reads.
        signup(newEmail(), "é".repeat(40))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("password"));
    }

    @Test
    void limitsLoginAttemptsPerIpAddress() throws Exception {
        String email = newEmail();
        for (int i = 0; i < 10; i++) {
            login(email, "wrong-password", "10.0.0.3").andExpect(status().isUnauthorized());
        }
        login(email, "wrong-password", "10.0.0.3")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        login(email, "wrong-password", "10.0.0.4").andExpect(status().isUnauthorized());
    }

    private ResultActions signup(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
                {"email": "%s", "password": "%s", "fullName": "Ada Lovelace"}
                """.formatted(email, password)));
    }

    private ResultActions login(String email, String password, String ip) throws Exception {
        return mvc.perform(post("/api/auth/login")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password)));
    }

    private static String newEmail() {
        return UUID.randomUUID() + "@test.dev";
    }
}
