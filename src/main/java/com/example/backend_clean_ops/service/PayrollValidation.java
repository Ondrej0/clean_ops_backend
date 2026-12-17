package com.example.backend_clean_ops.service;

import com.example.backend_clean_ops.dto.request.PayrollExportRequest.*;
import com.example.backend_clean_ops.enums.PayrollField;
import com.example.backend_clean_ops.repository.PayrollReportRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@Component @RequiredArgsConstructor
public class PayrollValidation {
    private final PayrollReportRepository repository;
    private static final Pattern FORMULA = Pattern.compile("^[\\p{Z}\\p{C}\\s]*[=+@-]");
    public static boolean dangerous(String text) {
        return FORMULA.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC)).find()
                || text.chars().anyMatch(Character::isISOControl);
    }

    public void validate(UUID tenant, Configuration config) {
        if (config.grouping() == PayrollField.Grouping.SHIFT && config.period() != Period.RANGE)
            throw new ResponseStatusException(BAD_REQUEST, "Individual shifts cannot be grouped into periods.");
        Set<PayrollField> selected = EnumSet.noneOf(PayrollField.class);
        Set<String> headers = new HashSet<>();
        for (var column : config.columns()) {
            var field = column.field();
            if (!selected.add(field) || !field.definition().supportedGroupings().contains(config.grouping()))
                throw new ResponseStatusException(BAD_REQUEST, "Choose distinct columns compatible with this grouping.");
            String header = column.header();
            if (!header.equals(header.strip()) || dangerous(header) || !headers.add(header.toLowerCase(Locale.ROOT)))
                throw new ResponseStatusException(BAD_REQUEST, "Choose unique, safe column headers without surrounding spaces.");
        }
        if (!repository.validFilters(tenant, config.employeeIds(), config.siteIds()))
            throw new ResponseStatusException(BAD_REQUEST, "Review the selected employees and sites. Some are unavailable or duplicated.");
    }
}
