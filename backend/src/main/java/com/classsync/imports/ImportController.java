package com.classsync.imports;

import com.classsync.auth.CanAccessStudent;
import com.classsync.common.ApiException;
import com.classsync.imports.ImportDtos.ImportAccepted;
import com.classsync.imports.ImportDtos.ImportDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/students/{studentId}/imports")
@CanAccessStudent
@Tag(name = "Imports")
public class ImportController {

    private final ImportJobService jobs;

    ImportController(ImportJobService jobs) {
        this.jobs = jobs;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Import courses from a CSV file",
            description = "Returns 202 with a job ID at once. Poll the job until it is DONE or FAILED.")
    public ResponseEntity<ImportAccepted> upload(
            @PathVariable Long studentId, @RequestPart MultipartFile file, Authentication authentication)
            throws IOException {
        if (file.isEmpty()) {
            throw ApiException.badRequest("EMPTY_FILE", "The file is empty.");
        }
        UUID jobId = jobs.submit(
                studentId, Long.parseLong(authentication.getName()), file.getOriginalFilename(), readText(file));
        return ResponseEntity.accepted()
                .location(URI.create("/api/students/" + studentId + "/imports/" + jobId))
                .body(new ImportAccepted(jobId, ImportStatus.QUEUED));
    }

    @GetMapping("/{jobId}")
    @Operation(summary = "Get the status and row errors of an import")
    public ImportDetails get(@PathVariable Long studentId, @PathVariable UUID jobId) {
        return jobs.getDetails(studentId, jobId);
    }

    /** Decodes strictly, so an .xlsx or image renamed to .csv is rejected here instead of being stored as garbage. */
    private static String readText(MultipartFile file) throws IOException {
        try {
            String text = StandardCharsets.UTF_8
                    .newDecoder()
                    .decode(ByteBuffer.wrap(file.getBytes()))
                    .toString();
            if (text.indexOf('\0') < 0) {
                return text;
            }
        } catch (CharacterCodingException e) {
            // fall through to the shared error below
        }
        throw ApiException.badRequest("NOT_A_TEXT_FILE", "The file is not a UTF-8 text file. Export it as CSV UTF-8.");
    }
}
