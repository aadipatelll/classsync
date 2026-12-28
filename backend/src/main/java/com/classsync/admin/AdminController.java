package com.classsync.admin;

import com.classsync.common.PageResponse;
import com.classsync.common.TextCleaner;
import com.classsync.imports.ImportDtos.ImportSummary;
import com.classsync.imports.ImportJobRepository;
import com.classsync.imports.ImportStatus;
import com.classsync.user.User;
import com.classsync.user.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only lists. The URL rule in SecurityConfig already requires ADMIN; the annotation is a second lock. */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin")
public class AdminController {

    public record StudentSummary(Long id, String email, String fullName, Instant createdAt) {
        static StudentSummary from(User user) {
            return new StudentSummary(user.getId(), user.getEmail(), user.getFullName(), user.getCreatedAt());
        }
    }

    private final UserRepository users;
    private final ImportJobRepository jobs;

    AdminController(UserRepository users, ImportJobRepository jobs) {
        this.users = users;
        this.jobs = jobs;
    }

    @GetMapping("/students")
    @Operation(summary = "List students, optionally filtered by name or email")
    public PageResponse<StudentSummary> students(
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        // The ID makes the order total. Without it, students with equal names could repeat or vanish between pages.
        PageRequest request = PageRequest.of(page, size, Sort.by("fullName", "id"));
        return PageResponse.from(
                users.searchStudents(TextCleaner.clean(search), request).map(StudentSummary::from));
    }

    @GetMapping("/imports")
    @Operation(summary = "List all imports, newest first")
    public PageResponse<ImportSummary> imports(
            @RequestParam(required = false) ImportStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.from(jobs.findHistory(status, PageRequest.of(page, size)));
    }
}
