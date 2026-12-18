package com.example.backend_clean_ops.config;

import com.example.backend_clean_ops.repository.ScheduleRepository;
import com.example.backend_clean_ops.service.ShiftGenerationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ShiftGenerationJob implements ApplicationRunner {
    private final ScheduleRepository schedules;
    private final ShiftGenerationService generation;

    @Override
    public void run(ApplicationArguments args) {
        replenish();
    }

    @Scheduled(cron = "0 0 0 * * *", zone = "Europe/London")
    public void replenish() {
        int created = 0;
        for (var id : schedules.findAssignedActiveScheduleIds()) {
            try {
                created += generation.replenish(id);
            } catch (RuntimeException ex) {
                log.error("Failed to generate shifts for schedule {}", id, ex);
            }
        }
        log.info("Generated {} missing shifts", created);
    }
}
