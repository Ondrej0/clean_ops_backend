package com.example.backend_clean_ops.service;

import com.example.backend_clean_ops.config.ShiftGenerationJob;
import com.example.backend_clean_ops.entity.*;
import com.example.backend_clean_ops.enums.DayOfWeek;
import com.example.backend_clean_ops.enums.ShiftStatus;
import com.example.backend_clean_ops.enums.UserRole;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {"spring.flyway.enabled=false", "spring.docker.compose.enabled=false"})
@Transactional
class ShiftGenerationIntegrationTest {
    @Autowired EntityManager em;
    @Autowired ShiftGenerationJob job;
    @Autowired ShiftGenerationService generation;

    @Test
    void startupAndMidnightFillOnlyMissingOrigins() {
        var tenant = Tenant.builder().name("Company").contactName("Pat").contactEmail("pat@example.com")
                .addressLine1("High Street").city("London").postcode("SW1A 1AA").build();
        em.persist(tenant);
        var cleaner = User.builder().tenant(tenant).firstName("Alex").lastName("Smith")
                .email("cleaner@example.com").passwordHash("unused").role(UserRole.CLEANER).build();
        em.persist(cleaner);
        var site = Site.builder().tenant(tenant).name("Office").hourlyRate(BigDecimal.TEN)
                .addressLine1("High Street").city("London").postcode("SW1A 1AA").build();
        em.persist(site);
        var schedule = Schedule.builder().tenant(tenant).site(site).name("Weekly").build();
        em.persist(schedule);
        em.persist(ScheduleAssignment.builder().schedule(schedule).tenant(tenant).user(cleaner).build());
        LocalDate first = generation.now().toLocalDate().plusDays(1);
        em.persist(ScheduleRule.builder().schedule(schedule).tenant(tenant)
                .dayOfWeek(DayOfWeek.valueOf(first.getDayOfWeek().name()))
                .startTime(LocalTime.of(22, 0)).endTime(LocalTime.of(2, 0)).build());

        job.run(null);
        var shifts = shifts(schedule);
        assertThat(shifts).hasSize(5);
        shifts.get(0).setStatus(ShiftStatus.CANCELLED);
        shifts.get(1).setRemovedAt(generation.now());
        var edited = shifts.get(2);
        edited.setManualOverride(true);
        edited.setScheduledStart(edited.getScheduledStart().plusHours(1));
        em.remove(shifts.get(3));
        em.flush();
        em.clear();

        job.replenish();
        job.run(null);
        assertThat(shifts(schedule)).extracting(Shift::getScheduledStart).containsExactly(
                first.atTime(22, 0), first.plusWeeks(1).atTime(22, 0), first.plusWeeks(2).atTime(23, 0),
                first.plusWeeks(3).atTime(22, 0), first.plusWeeks(4).atTime(22, 0));

        var future = first.atTime(23, 0);
        assertThat(generation.generate(em.find(Schedule.class, schedule.getId()),
                em.find(User.class, cleaner.getId()), future)).isEqualTo(1);
        assertThat(shifts(schedule)).hasSize(6);
        assertThat(shifts(schedule).getLast().getScheduledStart()).isEqualTo(first.plusWeeks(5).atTime(22, 0));
    }

    private List<Shift> shifts(Schedule schedule) {
        return em.createQuery("from Shift s where s.schedule = :schedule order by s.scheduledStart", Shift.class)
                .setParameter("schedule", schedule).getResultList();
    }
}
