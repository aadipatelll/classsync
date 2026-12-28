package com.classsync.auth;

import com.classsync.common.TextCleaner;
import com.classsync.user.Role;
import com.classsync.user.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Locale;

/** Request and response bodies for the auth endpoints. */
public final class AuthDtos {

    private AuthDtos() {}

    /** There is no role field on purpose: public sign-up can only ever create students. */
    public record SignupRequest(
            @NotBlank(message = "is required") @Email(message = "must be a valid email") @Size(max = 254) String email,
            @NotNull(message = "is required") @Size(min = 8, message = "must be at least 8 characters") String password,
            @NotBlank(message = "is required") @Size(max = 100) String fullName) {

        public SignupRequest {
            email = normalizeEmail(email);
            fullName = TextCleaner.clean(fullName);
        }
    }

    public record LoginRequest(
            @NotBlank(message = "is required") String email, @NotBlank(message = "is required") String password) {

        public LoginRequest {
            email = normalizeEmail(email);
        }
    }

    public record UserResponse(Long id, String email, String fullName, Role role) {
        public static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
        }
    }

    public record AuthResponse(String token, long expiresInSeconds, UserResponse user) {}

    static String normalizeEmail(String email) {
        return email == null ? null : TextCleaner.clean(email).toLowerCase(Locale.ROOT);
    }
}
