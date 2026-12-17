package com.example.backend_clean_ops.controller;

import com.example.backend_clean_ops.dto.responses.EmployeeFlagResponse;
import com.example.backend_clean_ops.service.SiteNoteService;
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

    @GetMapping("/sites/{siteId}/notes")
    public List<EmployeeFlagResponse> list(@PathVariable UUID siteId) {
        return notes.list(siteId);
    }

    @PostMapping("/sites/{siteId}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    public EmployeeFlagResponse create(@PathVariable UUID siteId, @Valid @RequestBody NoteRequest request) {
        return notes.create(siteId, request.message());
    }

    @PostMapping("/shifts/{shiftId}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    public EmployeeFlagResponse fromShift(@PathVariable UUID shiftId, @Valid @RequestBody NoteRequest request) {
        return notes.fromShift(shiftId, request.message());
    }
}
