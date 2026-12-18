package com.example.backend_clean_ops.service;

import com.example.backend_clean_ops.entity.Schedule;
import com.example.backend_clean_ops.entity.Shift;
import com.example.backend_clean_ops.entity.User;
import com.example.backend_clean_ops.enums.SiteStatus;
import com.example.backend_clean_ops.enums.UserRole;
import com.example.backend_clean_ops.repository.ScheduleAssignmentRepository;
import com.example.backend_clean_ops.repository.ScheduleRepository;
import com.example.backend_clean_ops.repository.ScheduleRuleRepository;
import com.example.backend_clean_ops.repository.ShiftRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.HashSet;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ShiftGenerationService {
    private static final int WEEKS = 5;
    private final ScheduleRepository schedules;
    private final ScheduleAssignmentRepository assignments;
    private final ScheduleRuleRepository rules;
    private final ShiftRepository shifts;
    private final Clock clock;

    LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ShiftTimingPolicy.ZONE);
    }

    @Transactional
    public int replenish(UUID scheduleId) {
        Schedule schedule = schedules.findForUpdate(scheduleId).orElse(null);
        if (schedule == null) return 0;

        LocalDateTime now = now();
        int created = 0;
        for (var assignment : assignments.findByScheduleId(scheduleId)) {
            created += generate(schedule, assignment.getUser(), now);
        }
        return created;
    }

    private record Slot(LocalDateTime start, LocalDateTime end) {}

    // All callers hold the schedule write lock until their transaction commits.
    int generate(Schedule schedule, User cleaner, LocalDateTime now) {
        if (!schedule.isActive() || schedule.getSite().getStatus() != SiteStatus.ACTIVE
                || !cleaner.isActive() || cleaner.getRole() != UserRole.CLEANER) return 0;

        var activeRules = rules.findAllByScheduleIdAndActiveTrue(schedule.getId());
        if (activeRules.isEmpty()) return 0;

        var occupied = new HashSet<Slot>();
        for (var origin : shifts.findOrigins(schedule.getId(), cleaner.getId(), now, now.plusWeeks(WEEKS))) {
            occupied.add(new Slot(origin.getStartTime(), origin.getEndTime()));
        }

        int created = 0;
        for (var rule : activeRules) {
            var weekday = DayOfWeek.valueOf(rule.getDayOfWeek().name());
            var first = now.toLocalDate().with(TemporalAdjusters.nextOrSame(weekday));
            if (first.atTime(rule.getStartTime()).isBefore(now)) first = first.plusWeeks(1);

            for (int i = 0; i < WEEKS; i++) {
                var date = first.plusWeeks(i);
                var start = date.atTime(rule.getStartTime());
                var end = date.atTime(rule.getEndTime());
                if (!end.isAfter(start)) end = end.plusDays(1);
                if (!occupied.add(new Slot(start, end))) continue;

                shifts.save(Shift.builder()
                        .tenant(schedule.getTenant()).site(schedule.getSite()).schedule(schedule)
                        .user(cleaner).shiftDate(date).scheduledStart(start).scheduledEnd(end)
                        .sourceUserId(cleaner.getId()).sourceScheduledStart(start).sourceScheduledEnd(end)
                        .build());
                created++;
            }
        }
        return created;
    }
}
