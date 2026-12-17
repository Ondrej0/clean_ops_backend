package com.example.backend_clean_ops.dto.responses;

import com.example.backend_clean_ops.enums.ShiftStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/** One current shift, independent of the number of flags, assignments or corrections. */
public record PayrollShift(UUID id, UUID employeeId, String firstName, String lastName, UUID siteId, String siteName,
        UUID scheduleId, String scheduleName, boolean override, LocalDate date, LocalDateTime scheduledStart,
        LocalDateTime scheduledEnd, LocalDateTime actualStart, LocalDateTime actualEnd, ShiftStatus status,
        BigDecimal rate, boolean pending) {}
