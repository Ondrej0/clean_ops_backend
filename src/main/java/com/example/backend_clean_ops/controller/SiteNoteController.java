package com.example.backend_clean_ops.controller;

import com.example.backend_clean_ops.dto.responses.EmployeeFlagResponse;
import com.example.backend_clean_ops.service.SiteNoteService;
import com.example.backend_clean_ops.enums.EmployeeFlagType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SiteNoteController {
    private final SiteNoteService notes;

    public record NoteRequest(@NotBlank @Size(max = 2000) String message) {}

    private EmployeeFlagType type(String kind) {
        return kind.equals("issues") ? EmployeeFlagType.SITE_ISSUE : EmployeeFlagType.SITE_NOTE;
    }

    @GetMapping("/sites/{siteId}/{kind:notes|issues}")
    public List<EmployeeFlagResponse> list(@PathVariable String kind, @PathVariable UUID siteId) {
        return notes.list(siteId, type(kind));
    }

    @PostMapping("/sites/{siteId}/{kind:notes|issues}")
    @ResponseStatus(HttpStatus.CREATED)
    public EmployeeFlagResponse create(@PathVariable String kind, @PathVariable UUID siteId, @Valid @RequestBody NoteRequest request) {
        return notes.create(siteId, request.message(), type(kind));
    }

    @PostMapping("/shifts/{shiftId}/{kind:notes|issues}")
    @ResponseStatus(HttpStatus.CREATED)
    public EmployeeFlagResponse fromShift(@PathVariable String kind, @PathVariable UUID shiftId, @Valid @RequestBody NoteRequest request) {
        return notes.fromShift(shiftId, request.message(), type(kind));
    }
}
