package com.example.backend_clean_ops.service;

import com.example.backend_clean_ops.dto.request.PayrollExportRequest;
import com.example.backend_clean_ops.dto.request.PayrollExportRequest.*;
import com.example.backend_clean_ops.dto.responses.PayrollShift;
import com.example.backend_clean_ops.enums.PayrollField;
import com.example.backend_clean_ops.enums.PayrollField.Grouping;
import com.example.backend_clean_ops.enums.ShiftStatus;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.math.BigDecimal;
import static com.example.backend_clean_ops.enums.PayrollField.*;
import static org.assertj.core.api.Assertions.*;

class PayrollAggregationServiceTest {
    private final PayrollAggregationService service = new PayrollAggregationService();
    private final UUID employee = UUID.randomUUID(), site = UUID.randomUUID();

    @Test void ukClockChangesMeasureElapsedTimeWithoutGuessingAmbiguousEndpoints() {
        assertThat(duration("2026-03-28T22:00","2026-03-29T03:00")).isEqualTo(14400);
        assertThat(duration("2026-10-24T22:00","2026-10-25T03:00")).isEqualTo(21600);
        assertThat(duration("2026-03-29T01:15","2026-03-29T03:00")).isNull();
        assertThat(duration("2026-10-25T01:15","2026-10-25T03:00")).isNull();
        assertThat(duration("2026-01-02T04:00","2026-01-02T02:00")).isNull();
    }

    @Test void secondsAreSummedBeforeRoundingAndRatesAreAppliedPerShift() {
        var a = shift("2026-01-02T12:00", 61, true, ShiftStatus.COMPLETED, "10.00");
        var b = shift("2026-01-04T12:00", 61, false, ShiftStatus.COMPLETED, "20.00");
        var report = service.aggregate(request(Grouping.EMPLOYEE_SITE, Period.WEEKLY, PERIOD_START, PERIOD_END,
                RECURRING_COUNT, ONE_OFF_COUNT, TOTAL_WORKED_HOURS, ESTIMATED_PAY, RECURRING_SCHEDULED_HOURS,
                RECURRING_DIFFERENCE), List.of(a,b));
        assertThat(report.rows()).hasSize(1);
        assertThat(report.rows().getFirst()).containsExactly(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-04"),
                1,1,new BigDecimal("0.03"),new BigDecimal("0.51"),new BigDecimal("1.00"),new BigDecimal("-0.98"));
    }

    @Test void shiftDetailsPreserveRawTimesButWithholdUnconfirmedMetrics() {
        var a = shift("2026-01-31T23:00", 5400, true, ShiftStatus.COMPLETED, "10.00");
        var b = shift("2026-01-02T04:00", null, false, ShiftStatus.NO_SHOW, null);
        var c = shift("2026-01-05T04:00", -10, false, ShiftStatus.COMPLETED, null);
        var report = service.aggregate(request(Grouping.SHIFT, Period.RANGE, SHIFT_ORIGIN, SHIFT_TYPE, ACTUAL_END,
                TOTAL_WORKED_HOURS, NO_SHOW_COUNT, INCOMPLETE_COUNT), List.of(a,b,c));
        assertThat(report.rows()).hasSize(3);
        assertThat(report.rows().getFirst()).containsExactly("ONE_OFF_OVERRIDE","Recurring",
                LocalDateTime.parse("2026-02-01T00:30"),new BigDecimal("1.50"),0,0);
        assertThat(report.rows().get(1)).containsExactly("ONE_OFF","One-off",null,null,1,0);
        assertThat(report.rows().get(2).get(3)).isNull();
        assertThat(report.summary().incompleteShifts()).isEqualTo(1);
        assertThat(report.summary().noShows()).isEqualTo(1);
    }

    @Test void boundedLargeReportKeepsOneRowPerGroupAndSumsEveryOccurrence() {
        var shifts = java.util.stream.IntStream.range(0, 50000)
                .mapToObj(i -> shift("2026-01-02T10:00",3600,i % 2 == 0,ShiftStatus.COMPLETED,"10.00")).toList();
        var report = service.aggregate(request(Grouping.EMPLOYEE, Period.RANGE, TOTAL_WORKED_HOURS, ONE_OFF_WORKED_HOURS,
                RECURRING_COUNT, ONE_OFF_COUNT, ESTIMATED_PAY), shifts);
        assertThat(report.rows()).hasSize(1);
        assertThat(report.rows().getFirst()).containsExactly(new BigDecimal("50000.00"),new BigDecimal("25000.00"),
                25000,25000,new BigDecimal("500000.00"));
    }

    @Test void mixedGroupKeepsConfirmedHoursAndSuppressesIncompleteDifferences() {
        var a = shift("2026-01-02T08:00",3600,true,ShiftStatus.COMPLETED,"11.00");
        var b = shift("2026-01-03T12:00",null,false,ShiftStatus.SCHEDULED,null);
        var report = service.aggregate(request(Grouping.EMPLOYEE, Period.RANGE, TOTAL_WORKED_HOURS, ONE_OFF_WORKED_HOURS,
                HOURS_DIFFERENCE, ESTIMATED_PAY, SCHEDULED_HOURS), List.of(a,b));
        assertThat(report.rows().getFirst()).containsExactly(new BigDecimal("1.00"),null,null,null,new BigDecimal("2.00"));
        assertThat(report.issues()).hasSize(1);
    }

    private Long duration(String start, String end) {
        return ShiftCalculations.elapsedSeconds(LocalDateTime.parse(start), LocalDateTime.parse(end));
    }

    private PayrollExportRequest request(Grouping grouping, Period period, PayrollField... fields) {
        var cols = Arrays.stream(fields).map(f -> new Column(f, f.name())).toList();
        return new PayrollExportRequest(LocalDate.parse("2026-01-01"),LocalDate.parse("2026-01-31"),
                new Configuration(List.of(),List.of(),ShiftFilter.BOTH, grouping, period, Format.XLSX,cols),null,null);
    }

    private PayrollShift shift(String start, Integer seconds, boolean linked, ShiftStatus status, String rate) {
        var t = LocalDateTime.parse(start);
        return new PayrollShift(UUID.randomUUID(),employee,"Alex","Brown",site,"Office",linked ? UUID.randomUUID() : null,
                linked ? "Regular" : null,true,t.toLocalDate(),t,t.plusHours(1),seconds == null ? null : t,
                seconds == null ? null : t.plusSeconds(seconds),status,rate == null ? null : new BigDecimal(rate),false);
    }
}
