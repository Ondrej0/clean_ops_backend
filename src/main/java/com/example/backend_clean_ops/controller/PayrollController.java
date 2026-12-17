package com.example.backend_clean_ops.controller;

import com.example.backend_clean_ops.dto.request.PayrollExportRequest;
import com.example.backend_clean_ops.dto.request.PayrollExportRequest.*;
import com.example.backend_clean_ops.service.*;
import com.example.backend_clean_ops.service.PayrollTemplateService.*;
import com.example.backend_clean_ops.service.PayrollExportService.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.util.*;

@RestController @RequiredArgsConstructor
@RequestMapping("/api/payroll")
public class PayrollController {
    private final PayrollExportService exports;
    private final PayrollTemplateService templates;
    private final PayrollFileWriter writer;

    @GetMapping("/exports/options")
    public Options options() { return exports.options(); }

    @PostMapping("/exports/preview")
    public Report preview(@Valid @RequestBody PayrollExportRequest request) { return exports.report(request, false); }

    @PostMapping("/exports/download")
    public ResponseEntity<byte[]> download(@Valid @RequestBody PayrollExportRequest request) throws IOException {
        var report = exports.report(request, true);
        boolean excel = request.configuration().format() == Format.XLSX;
        var filename = "cleanops-payroll-" + request.fromDate() + "-" + request.toDate() + (excel ? ".xlsx" : ".csv");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .contentType(MediaType.parseMediaType(excel ?
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" : "text/csv;charset=UTF-8"))
                .body(excel ? writer.excel(report) : writer.csv(report));
    }

    @GetMapping("/templates")
    public List<Entry> list() { return templates.list(); }

    @GetMapping("/templates/{id}")
    public Template load(@PathVariable UUID id) { return templates.load(id); }

    @PostMapping("/templates") @ResponseStatus(HttpStatus.CREATED)
    public Template create(@Valid @RequestBody SaveTemplate template) { return templates.save(null, template); }

    @PutMapping("/templates/{id}")
    public Template update(@PathVariable UUID id, @Valid @RequestBody SaveTemplate template) {
        return templates.save(id, template);
    }

    @DeleteMapping("/templates/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) { templates.delete(id); }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> invalid(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message",
                Objects.requireNonNullElse(ex.getReason(), "The requested resource is unavailable.")));
    }

    @ExceptionHandler({DataIntegrityViolationException.class, OptimisticLockingFailureException.class})
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String, String> conflict() {
        return Map.of("message", "This template name is taken or the template was changed. Reload or choose another name.");
    }
}
