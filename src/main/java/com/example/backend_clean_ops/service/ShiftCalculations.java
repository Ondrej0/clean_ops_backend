package com.example.backend_clean_ops.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;

public final class ShiftCalculations {
    private ShiftCalculations() {}

    public static String origin(boolean scheduled, boolean override) {
        return !scheduled ? "ONE_OFF" : override ? "ONE_OFF_OVERRIDE" : "SCHEDULED_OCCURRENCE";
    }

    // A local timestamp inside a clock change gap or overlap cannot identify one instant.
    public static Long elapsedSeconds(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null) return null;
        var rules = ShiftTimingPolicy.ZONE.getRules();
        if (rules.getValidOffsets(start).size() != 1 || rules.getValidOffsets(end).size() != 1) return null;
        long seconds = Duration.between(start.atZone(ShiftTimingPolicy.ZONE), end.atZone(ShiftTimingPolicy.ZONE)).getSeconds();
        return seconds > 0 ? seconds : null;
    }

    public static BigDecimal estimate(BigDecimal rate, long seconds) {
        return rate == null || seconds <= 0 ? null :
                rate.multiply(BigDecimal.valueOf(seconds)).divide(BigDecimal.valueOf(3600), 2, RoundingMode.HALF_UP);
    }
}
