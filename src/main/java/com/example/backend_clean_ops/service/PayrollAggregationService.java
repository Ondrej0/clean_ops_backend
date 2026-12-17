package com.example.backend_clean_ops.service;

import com.example.backend_clean_ops.dto.request.PayrollExportRequest;
import com.example.backend_clean_ops.dto.responses.PayrollShift;
import com.example.backend_clean_ops.enums.PayrollField;
import com.example.backend_clean_ops.enums.ShiftStatus;
import org.springframework.stereotype.Service;
import java.math.*;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

@Service
public class PayrollAggregationService {
    public record Issue(UUID shiftId, UUID employeeId, String employee, String site, LocalDate date, String reason) {}
    public record Summary(int matchedShifts, int completedShifts, int incompleteShifts, int pendingReview,
                          int noShows, int missingRates, int invalidSchedules) {}
    public record Result(List<List<Object>> rows, Summary summary, List<Issue> issues) {}
    private record Key(LocalDate period, UUID employee, UUID site, UUID shift) {}

    public Result aggregate(PayrollExportRequest request, List<PayrollShift> shifts) {
        var config = request.configuration();
        Map<Key, Group> groups = new LinkedHashMap<>();
        List<Issue> issues = new ArrayList<>();
        boolean includeRates = config.columns().stream().anyMatch(c ->
                c.field() == PayrollField.HOURLY_RATE || c.field() == PayrollField.ESTIMATED_PAY);
        int completed = 0, pending = 0, incomplete = 0, noShows = 0, missingRates = 0, invalidSchedules = 0;
        for (var s : shifts) {
            LocalDate start = switch (config.period()) {
                case RANGE -> request.fromDate();
                case DAILY -> s.date();
                case WEEKLY -> s.date().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                case MONTHLY -> s.date().withDayOfMonth(1);
            };
            LocalDate end = switch (config.period()) {
                case RANGE -> request.toDate();
                case DAILY -> start;
                case WEEKLY -> start.plusDays(6);
                case MONTHLY -> start.with(TemporalAdjusters.lastDayOfMonth());
            };
            var key = switch (config.grouping()) {
                case SHIFT -> new Key(start, null, null, s.id());
                case EMPLOYEE -> new Key(start, s.employeeId(), null, null);
                case SITE -> new Key(start, null, s.siteId(), null);
                case EMPLOYEE_SITE -> new Key(start, s.employeeId(), s.siteId(), null);
            };
            var group = groups.computeIfAbsent(key, ignored -> new Group(s,
                    start.isBefore(request.fromDate()) ? request.fromDate() : start,
                    end.isAfter(request.toDate()) ? request.toDate() : end));
            var bucket = s.scheduleId() == null ? group.oneOff : group.recurring;
            Long scheduled = ShiftCalculations.elapsedSeconds(s.scheduledStart(), s.scheduledEnd());
            Long worked = ShiftCalculations.elapsedSeconds(s.actualStart(), s.actualEnd());
            List<String> reasons = new ArrayList<>();
            if (scheduled == null) {
                invalidSchedules++;
                bucket.invalidSchedule = true;
                reasons.add("Invalid or ambiguous scheduled time");
            } else bucket.scheduled += scheduled;

            if (s.pending()) {
                pending++;
                group.pending++;
                reasons.add("Attendance awaiting review");
            } else if (s.status() == ShiftStatus.NO_SHOW) {
                noShows++;
                group.noShows++;
                reasons.add("No-show");
            } else if (s.status() != ShiftStatus.COMPLETED || worked == null) {
                incomplete++;
                group.incomplete++;
                reasons.add(s.status() == ShiftStatus.SCHEDULED ? "Not started" :
                        s.actualEnd() == null ? "Missing clock-out" : "Incomplete, invalid or ambiguous attendance");
            } else {
                completed++;
                bucket.count++;
                bucket.worked += worked;
                var estimate = ShiftCalculations.estimate(s.rate(), worked);
                if (estimate == null) {
                    group.missingRate = true;
                    if (includeRates) {
                        missingRates++;
                        reasons.add("No recorded site rate");
                    }
                } else group.pay = group.pay.add(estimate);
            }
            if (worked == null || s.status() != ShiftStatus.COMPLETED || s.pending()) bucket.unknown++;
            if (!reasons.isEmpty()) issues.add(new Issue(s.id(), s.employeeId(), s.firstName() + " " + s.lastName(),
                    s.siteName(), s.date(), String.join(", ", reasons)));
        }
        var rows = groups.values().stream().map(group -> config.columns().stream()
                .map(c -> group.value(c.field())).toList()).toList();
        return new Result(rows, new Summary(shifts.size(), completed, incomplete, pending, noShows,
                missingRates, invalidSchedules), issues);
    }

    private static BigDecimal hours(long seconds) {
        return BigDecimal.valueOf(seconds).divide(BigDecimal.valueOf(3600), 2, RoundingMode.HALF_UP);
    }

    private static final class Bucket {
        long scheduled, worked;
        int count, unknown;
        boolean invalidSchedule;

        BigDecimal confirmedHours() {
            return count == 0 && unknown > 0 ? null : hours(worked);
        }
    }

    private static final class Group {
        final PayrollShift first;
        final LocalDate start, end;
        final Bucket recurring = new Bucket(), oneOff = new Bucket();
        int pending, noShows, incomplete;
        boolean missingRate;
        BigDecimal pay = BigDecimal.ZERO;

        Group(PayrollShift first, LocalDate start, LocalDate end) {
            this.first = first;
            this.start = start;
            this.end = end;
        }

        Object value(PayrollField field) {
            var s = first;
            boolean known = recurring.count + oneOff.count > 0;
            boolean invalid = recurring.invalidSchedule || oneOff.invalidSchedule;
            boolean partial = recurring.unknown + oneOff.unknown > 0;
            long total = recurring.worked + oneOff.worked;
            long scheduled = recurring.scheduled + oneOff.scheduled;
            return switch (field) {
                case EMPLOYEE_ID -> s.employeeId().toString();
                case EMPLOYEE_FIRST_NAME -> s.firstName();
                case EMPLOYEE_LAST_NAME -> s.lastName();
                case EMPLOYEE_FULL_NAME -> s.firstName() + " " + s.lastName();
                case SITE_ID -> s.siteId().toString();
                case SITE_NAME -> s.siteName();
                case PERIOD_START -> start;
                case PERIOD_END -> end;
                case SHIFT_DATE -> s.date();
                case SHIFT_TYPE -> s.scheduleId() == null ? "One-off" : "Recurring";
                case SHIFT_ORIGIN -> ShiftCalculations.origin(s.scheduleId() != null, s.override());
                case SHIFT_STATUS -> s.status().name();
                case SCHEDULE_NAME -> s.scheduleName();
                case SCHEDULED_START -> s.scheduledStart();
                case SCHEDULED_END -> s.scheduledEnd();
                case ACTUAL_START -> s.actualStart();
                case ACTUAL_END -> s.actualEnd();
                case SCHEDULED_HOURS -> invalid ? null : hours(scheduled);
                case RECURRING_SCHEDULED_HOURS -> recurring.invalidSchedule ? null : hours(recurring.scheduled);
                case RECURRING_WORKED_HOURS -> recurring.confirmedHours();
                case ONE_OFF_WORKED_HOURS -> oneOff.confirmedHours();
                case TOTAL_WORKED_HOURS -> known ? hours(total) : null;
                case HOURS_DIFFERENCE -> invalid || partial ? null : hours(total - scheduled);
                case RECURRING_DIFFERENCE -> recurring.invalidSchedule || recurring.unknown > 0 ? null :
                        hours(recurring.worked - recurring.scheduled);
                case RECURRING_COUNT -> recurring.count;
                case ONE_OFF_COUNT -> oneOff.count;
                case PENDING_COUNT -> pending;
                case NO_SHOW_COUNT -> noShows;
                case INCOMPLETE_COUNT -> incomplete;
                case HOURLY_RATE -> s.rate();
                case ESTIMATED_PAY -> known && !missingRate && !partial ? pay : null;
            };
        }
    }
}
