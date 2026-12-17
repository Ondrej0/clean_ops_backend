package com.example.backend_clean_ops.enums;

import java.util.List;
import static com.example.backend_clean_ops.enums.PayrollField.Grouping.*;
import static com.example.backend_clean_ops.enums.PayrollField.Type.*;

public enum PayrollField {
    EMPLOYEE_ID("Employee ID", TEXT, SHIFT, EMPLOYEE, EMPLOYEE_SITE),
    EMPLOYEE_FIRST_NAME("First name", TEXT, SHIFT, EMPLOYEE, EMPLOYEE_SITE),
    EMPLOYEE_LAST_NAME("Last name", TEXT, SHIFT, EMPLOYEE, EMPLOYEE_SITE),
    EMPLOYEE_FULL_NAME("Employee", TEXT, SHIFT, EMPLOYEE, EMPLOYEE_SITE),
    SITE_ID("Site ID", TEXT, SHIFT, SITE, EMPLOYEE_SITE),
    SITE_NAME("Site", TEXT, SHIFT, SITE, EMPLOYEE_SITE),
    PERIOD_START("Period start", DATE, EMPLOYEE, SITE, EMPLOYEE_SITE),
    PERIOD_END("Period end", DATE, EMPLOYEE, SITE, EMPLOYEE_SITE),
    SHIFT_DATE("Shift date", DATE, SHIFT),
    SHIFT_TYPE("Shift type", TEXT, SHIFT),
    SHIFT_ORIGIN("Shift origin", TEXT, SHIFT),
    SHIFT_STATUS("Shift status", TEXT, SHIFT),
    SCHEDULE_NAME("Schedule", TEXT, SHIFT),
    SCHEDULED_START("Scheduled start", DATETIME, SHIFT),
    SCHEDULED_END("Scheduled end", DATETIME, SHIFT),
    ACTUAL_START("Clock-in", DATETIME, SHIFT),
    ACTUAL_END("Clock-out", DATETIME, SHIFT),
    SCHEDULED_HOURS("Scheduled hours", DECIMAL),
    RECURRING_SCHEDULED_HOURS("Recurring scheduled hours", DECIMAL),
    RECURRING_WORKED_HOURS("Recurring hours worked", DECIMAL),
    ONE_OFF_WORKED_HOURS("One-off hours worked", DECIMAL),
    TOTAL_WORKED_HOURS("Total hours worked", DECIMAL),
    HOURS_DIFFERENCE("Hours difference", DECIMAL),
    RECURRING_DIFFERENCE("Recurring hours difference", DECIMAL),
    RECURRING_COUNT("Completed recurring shifts", INTEGER, EMPLOYEE, SITE, EMPLOYEE_SITE),
    ONE_OFF_COUNT("Completed one-off shifts", INTEGER, EMPLOYEE, SITE, EMPLOYEE_SITE),
    INCOMPLETE_COUNT("Incomplete shifts", INTEGER),
    NO_SHOW_COUNT("No-shows", INTEGER),
    PENDING_COUNT("Pending review", INTEGER),
    HOURLY_RATE("Recorded site rate", DECIMAL, SHIFT),
    ESTIMATED_PAY("Estimated pay", DECIMAL);

    public enum Grouping { SHIFT, EMPLOYEE, SITE, EMPLOYEE_SITE }
    public enum Type { TEXT, DATE, DATETIME, DECIMAL, INTEGER }
    public record Definition(PayrollField field, String defaultHeader, Type type, List<Grouping> supportedGroupings) {}

    private final String header;
    private final Type type;
    private final List<Grouping> groups;

    PayrollField(String header, Type type, Grouping... groups) {
        this.header = header;
        this.type = type;
        this.groups = List.of(groups.length == 0 ? Grouping.values() : groups);
    }

    public Definition definition() { return new Definition(this, header, type, groups); }
}
