package com.classsync.auth;

import com.classsync.auth.AuthDtos.AuthResponse;
import com.classsync.auth.AuthDtos.LoginRequest;
import com.classsync.auth.AuthDtos.SignupRequest;
import com.classsync.auth.AuthDtos.UserResponse;
import com.classsync.common.ApiException;
import com.classsync.user.Role;
import com.classsync.user.User;
import com.classsync.user.UserRepository;
import java.nio.charset.StandardCharsets;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    /** BCrypt only reads the first 72 bytes, so a longer password would give false confidence. */
    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwt;
    private final String dummyHash;

    AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwt) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwt = jwt;
        this.dummyHash = passwordEncoder.encode("timing-equalizer");
    }

    public AuthResponse signup(SignupRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw ApiException.invalidField("password", "must be at most 72 bytes");
        }
        User user = new User(
                request.email(), passwordEncoder.encode(request.password()), request.fullName(), Role.STUDENT);
        try {
            return toResponse(users.saveAndFlush(user));
        } catch (DataIntegrityViolationException e) {
            // Rely on the unique constraint: checking first would leave a gap between check and insert.
            throw ApiException.conflict("EMAIL_TAKEN", "An account with this email already exists.");
        }
    }

    public AuthResponse login(LoginRequest request) {
        User user = users.findByEmail(request.email()).orElse(null);
        // Always do one hash comparison, so response time does not reveal whether the email exists.
        String hash = user == null ? dummyHash : user.getPasswordHash();
        boolean matches = passwordEncoder.matches(request.password(), hash);
        if (user == null || !matches) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", "Email or password is incorrect.");
        }
        return toResponse(user);
    }

    private AuthResponse toResponse(User user) {
        return new AuthResponse(jwt.createToken(user), jwt.ttlSeconds(), UserResponse.from(user));
    }
}
