package com.example.backend_clean_ops.dto.request;

import com.example.backend_clean_ops.enums.PayrollField;
import com.example.backend_clean_ops.enums.PayrollField.Grouping;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record PayrollExportRequest(
        @NotNull LocalDate fromDate, @NotNull LocalDate toDate, @NotNull @Valid Configuration configuration,
        @Size(max = 64) String fingerprint, Boolean acknowledgeWarnings) {
    public enum Period { RANGE, DAILY, WEEKLY, MONTHLY }
    public enum ShiftFilter { BOTH, RECURRING, ONE_OFF }
    public enum Format { XLSX, CSV }

    public record Column(@NotNull PayrollField field, @NotBlank @Size(max = 100) String header) {}
    public record Configuration(
            @NotNull @Size(max = 500) List<@NotNull UUID> employeeIds,
            @NotNull @Size(max = 500) List<@NotNull UUID> siteIds,
            @NotNull ShiftFilter shiftType, @NotNull Grouping grouping,
            @NotNull Period period, @NotNull Format format,
            @NotEmpty @Size(max = 40) List<@NotNull @Valid Column> columns) {}
    public record SaveTemplate(@NotBlank @Size(max = 100) String name, @NotNull @Valid Configuration configuration,
                               @PositiveOrZero Long version) {}
}
