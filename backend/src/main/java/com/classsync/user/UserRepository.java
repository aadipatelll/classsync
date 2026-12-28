package com.classsync.user;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    Optional<User> findByIdAndRole(Long id, Role role);

    boolean existsByIdAndRole(Long id, Role role);

    @Query("""
            SELECT u FROM User u
            WHERE u.role = com.classsync.user.Role.STUDENT
              AND (LOWER(u.fullName) LIKE LOWER(CONCAT('%', :search, '%')) OR u.email LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    Page<User> searchStudents(String search, Pageable pageable);

    @Query(value = "SELECT schedule_version FROM users WHERE id = :studentId AND role = 'STUDENT'", nativeQuery = true)
    Optional<Long> findScheduleVersion(long studentId);

    /** Must run in the same transaction as the course change, so both become visible together. */
    @Modifying
    @Query(value = "UPDATE users SET schedule_version = schedule_version + 1 WHERE id = :studentId", nativeQuery = true)
    void incrementScheduleVersion(long studentId);
}
