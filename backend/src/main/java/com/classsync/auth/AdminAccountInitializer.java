package com.classsync.auth;

import com.classsync.config.ClassSyncProperties;
import com.classsync.user.Role;
import com.classsync.user.User;
import com.classsync.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Admins cannot sign up, so the first one comes from configuration (ADMIN_EMAIL and ADMIN_PASSWORD). */
@Component
public class AdminAccountInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminAccountInitializer.class);

    private final ClassSyncProperties.Admin admin;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    AdminAccountInitializer(ClassSyncProperties properties, UserRepository users, PasswordEncoder passwordEncoder) {
        this.admin = properties.admin();
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!admin.isConfigured()) {
            return;
        }
        String email = AuthDtos.normalizeEmail(admin.email());
        if (!users.existsByEmail(email)) {
            users.save(new User(email, passwordEncoder.encode(admin.password()), "Administrator", Role.ADMIN));
            log.info("Created the initial admin account");
        }
    }
}
