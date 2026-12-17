package com.example.backend_clean_ops.service;

import com.example.backend_clean_ops.dto.request.PayrollExportRequest;
import com.example.backend_clean_ops.dto.request.PayrollExportRequest.Format;
import com.example.backend_clean_ops.enums.PayrollField;
import com.example.backend_clean_ops.enums.UserRole;
import com.example.backend_clean_ops.repository.PayrollReportRepository;
import com.example.backend_clean_ops.repository.PayrollReportRepository.Choice;
import com.example.backend_clean_ops.service.PayrollAggregationService.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import java.io.OutputStream;
import java.security.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import static org.springframework.http.HttpStatus.*;

@Service @RequiredArgsConstructor @Transactional(readOnly = true)
public class PayrollExportService {
    private final CurrentEmployee current;
    private final PayrollReportRepository repository;
    private final PayrollValidation validation;
    private final PayrollAggregationService aggregation;
    private final JsonMapper json;

    private static final int MAX_SHIFTS = 50000, MAX_CELLS = 200000, PREVIEW_SIZE = 50;
    public record Options(List<PayrollField.Definition> fields, List<Choice> employees, List<Choice> sites) {}
    public record Header(PayrollField field, String header, PayrollField.Type type) {}
    public record Report(String timezone, List<Header> columns, List<List<Object>> rows, int totalRows,
                         Summary summary, List<String> warnings, List<Issue> issues, int issueCount, String fingerprint) {}

    public Options options() {
        var tenant = current.require(UserRole.MANAGER).getTenant().getId();
        return new Options(Arrays.stream(PayrollField.values()).map(PayrollField::definition).toList(),
                repository.employees(tenant), repository.sites(tenant));
    }

    public Report report(PayrollExportRequest request, boolean download) {
        var tenant = current.require(UserRole.MANAGER).getTenant().getId();
        long days = ChronoUnit.DAYS.between(request.fromDate(), request.toDate());
        if (days < 0 || days >= 366 || request.fromDate().getYear() < 1900 || request.toDate().getYear() > 9999)
            throw new ResponseStatusException(BAD_REQUEST, "Select an ordered range of up to 366 days from 1900 to 9999.");
        var config = request.configuration();
        validation.validate(tenant, config);
        int limit = config.grouping() == PayrollField.Grouping.SHIFT
                ? Math.min(MAX_SHIFTS, MAX_CELLS / config.columns().size()) : MAX_SHIFTS;
        var shifts = repository.shifts(tenant, request, limit + 1);
        if (shifts.size() > limit) throw tooLarge();
        var data = aggregation.aggregate(request, shifts);
        int total = data.rows().size();
        if ((long) total * config.columns().size() > MAX_CELLS) throw tooLarge();
        var headers = config.columns().stream().map(c -> new Header(c.field(), c.header(), c.field().definition().type())).toList();
        List<String> warnings = new ArrayList<>();
        if (!data.issues().isEmpty()) warnings.add("Review flagged shifts. Hours include confirmed attendance only. Incomplete differences and estimates are blank.");
        var rows = data.rows();
        if (config.format() == Format.CSV && rows.stream().flatMap(List::stream)
                .anyMatch(v -> v instanceof String s && PayrollValidation.dangerous(s))) {
            warnings.add("Potential formulas in CSV text have been prefixed with an apostrophe. Use Excel to preserve the original text.");
            rows = rows.stream().map(row -> row.stream().map(v ->
                    v instanceof String s && PayrollValidation.dangerous(s) ? "'" + s : v).toList()).toList();
        }
        String fingerprint = fingerprint(List.of(tenant, request.fromDate(), request.toDate(), config, rows,
                data.summary(), data.issues(), warnings));
        if (download) {
            if (!fingerprint.equals(request.fingerprint()))
                throw new ResponseStatusException(CONFLICT, "The report has changed. Refresh the preview before downloading.");
            if (!warnings.isEmpty() && !Boolean.TRUE.equals(request.acknowledgeWarnings()))
                throw new ResponseStatusException(BAD_REQUEST, "Review and acknowledge the report warnings first.");
        }
        return new Report(ShiftTimingPolicy.ZONE.getId(), headers, download ? rows : rows.subList(0, Math.min(total, PREVIEW_SIZE)),
                total, data.summary(), warnings, data.issues().stream().limit(PREVIEW_SIZE).toList(), data.issues().size(), fingerprint);
    }

    private String fingerprint(Object value) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            json.writeValue(new DigestOutputStream(OutputStream.nullOutputStream(), digest), value);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    private ResponseStatusException tooLarge() {
        return new ResponseStatusException(BAD_REQUEST, "Report too large. Choose fewer dates, sites, employees or columns.");
    }
}
