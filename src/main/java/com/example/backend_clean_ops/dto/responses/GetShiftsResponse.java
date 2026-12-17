package com.example.backend_clean_ops.dto.responses;

import com.example.backend_clean_ops.enums.ShiftStatus;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.math.BigDecimal;

public record GetShiftsResponse(String timezone, LocalDate fromDate, LocalDate toDate, List<ShiftDetails> shifts, LocalDate earliestShiftDate) {
    public GetShiftsResponse(String timezone, LocalDate fromDate, LocalDate toDate, List<ShiftDetails> shifts) {
        this(timezone, fromDate, toDate, shifts, null);
    }
    public record SiteDetails(UUID id, String name) {}
    public record EmployeeDetails(UUID id, String firstName, String lastName) {}
    public record AttendanceException(String status, String message) {}
    public record ShiftOfferState(OffsetDateTime offeredAt, EmployeeDetails offeredBy) {}

    public record ShiftDetails(
            UUID id, SiteDetails site, EmployeeDetails employee, String scheduleName,
            OffsetDateTime scheduledStart, OffsetDateTime scheduledEnd,
            OffsetDateTime actualStart, OffsetDateTime actualEnd, ShiftStatus status,
            OffsetDateTime clockInOpensAt, OffsetDateTime clockInDeadline,
            OffsetDateTime clockOutDeadline,
            boolean canClockIn, boolean canClockOut, boolean requiresManagerCorrection,
            String origin, boolean managerEditable, AttendanceException attendanceException, ShiftOfferState offer,
            BigDecimal hourlyRate, BigDecimal estimatedPay, boolean provisionalRate
    ) {}
}
