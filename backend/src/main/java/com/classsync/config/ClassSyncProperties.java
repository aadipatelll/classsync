package com.classsync.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Type-safe settings under "classsync.*". Invalid values stop the app at startup. */
@Validated
@ConfigurationProperties("classsync")
public record ClassSyncProperties(
        @Valid @NotNull Jwt jwt,
        @Valid @NotNull LoginRateLimit loginRateLimit,
        @Valid @NotNull ScheduleCache scheduleCache,
        @Valid @NotNull Imports imports,
        @NotNull Admin admin) {

    /** HS256 needs a key of at least 256 bits, which is 32 bytes. */
    public record Jwt(
            @NotNull @Size(min = 32, message = "must be at least 32 characters") String secret,
            @NotNull Duration ttl) {}

    public record LoginRateLimit(@Min(1) int maxAttempts, @NotNull Duration window) {}

    public record ScheduleCache(@NotNull Duration ttl) {}

    public record Imports(@Min(1) int threads, @Min(1) int queueCapacity, @NotNull Duration sweepInterval) {}

    public record Admin(String email, String password) {
        public boolean isConfigured() {
            return email != null && !email.isBlank() && password != null && !password.isBlank();
        }
    }
}
