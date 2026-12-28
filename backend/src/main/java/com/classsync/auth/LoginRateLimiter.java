package com.classsync.auth;

import com.classsync.common.RateLimitedException;
import com.classsync.config.ClassSyncProperties;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/** Fixed-window limit on login attempts per client IP. The counter is in Redis, so all instances share it. */
@Component
public class LoginRateLimiter {

    /** A script runs atomically. Separate INCR and EXPIRE calls could leave a counter that never expires. */
    private static final RedisScript<Long> COUNT_ATTEMPT = RedisScript.of("""
            local attempts = redis.call('INCR', KEYS[1])
            if attempts == 1 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return attempts
            """, Long.class);

    private static final Logger log = LoggerFactory.getLogger(LoginRateLimiter.class);

    private final StringRedisTemplate redis;
    private final int maxAttempts;
    private final Duration window;

    LoginRateLimiter(StringRedisTemplate redis, ClassSyncProperties properties) {
        this.redis = redis;
        this.maxAttempts = properties.loginRateLimit().maxAttempts();
        this.window = properties.loginRateLimit().window();
    }

    public void check(String clientIp) {
        Long attempts;
        try {
            attempts = redis.execute(
                    COUNT_ATTEMPT, List.of("login-attempts:" + clientIp), String.valueOf(window.toMillis()));
        } catch (DataAccessException e) {
            // Fail open: a Redis outage should not lock everyone out. BCrypt still slows down guessing.
            log.warn("Login rate limiter unavailable, allowing the attempt", e);
            return;
        }
        if (attempts != null && attempts > maxAttempts) {
            throw new RateLimitedException(window);
        }
    }
}
