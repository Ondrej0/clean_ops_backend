package com.example.backend_clean_ops.repository;

import com.example.backend_clean_ops.entity.Shift;
import com.example.backend_clean_ops.enums.ShiftStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface ShiftRepository extends JpaRepository<Shift, UUID> {
    @Query("select min(s.shiftDate) from Shift s where s.tenant.id = :tenantId and s.user.id = :userId and s.removedAt is null")
    LocalDate earliestShiftDate(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId);
    @Query("""
            select s from Shift s join fetch s.site join fetch s.user left join fetch s.schedule
            where s.tenant.id = :tenantId and s.user.id = :userId and s.removedAt is null
              and s.scheduledStart < :until and s.scheduledEnd > :from
            order by s.scheduledStart, s.id
            """)
    List<Shift> findInWindow(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId,
                             @Param("from") LocalDateTime from, @Param("until") LocalDateTime until);

    @Query("""
            select s from Shift s join fetch s.site join fetch s.user left join fetch s.schedule
            where s.tenant.id = :tenantId and s.site.id = :siteId and s.removedAt is null
              and s.scheduledStart < :until and s.scheduledEnd > :from
            order by s.scheduledStart, s.id
            """)
    List<Shift> findBySiteInWindow(@Param("tenantId") UUID tenantId, @Param("siteId") UUID siteId,
                                   @Param("from") LocalDateTime from, @Param("until") LocalDateTime until);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Shift s where s.id = :id and s.removedAt is null")
    Optional<Shift> findForAttendance(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Shift s join fetch s.tenant join fetch s.site join fetch s.user left join fetch s.schedule where s.id = :id and s.removedAt is null")
    Optional<Shift> findForManagerUpdate(@Param("id") UUID id);

    @org.springframework.data.jpa.repository.Modifying
    @Query("delete from Shift s where s.schedule.id = :scheduleId and s.scheduledStart >= :from and s.status = :status and s.manualOverride = false")
    long deleteGeneratedBySchedule(@Param("scheduleId") UUID scheduleId, @Param("from") LocalDateTime from,
                                   @Param("status") ShiftStatus status);

    // Include removed and cancelled shifts, even when their current times or cleaner changed.
    @Query("""
            select s.sourceScheduledStart as startTime, s.sourceScheduledEnd as endTime
            from Shift s where s.schedule.id = :scheduleId and s.sourceUserId = :userId
              and s.sourceScheduledStart between :from and :until
            """)
    List<Origin> findOrigins(@Param("scheduleId") UUID scheduleId, @Param("userId") UUID userId,
                             @Param("from") LocalDateTime from, @Param("until") LocalDateTime until);

    interface Origin {
        LocalDateTime getStartTime();
        LocalDateTime getEndTime();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select s from Shift s
            where s.status = :scheduledStatus
              and s.actualStart is null
              and s.actualEnd is null
              and s.removedAt is null
              and s.scheduledEnd <= :now
            """)
    List<Shift> findUnstartedScheduledShiftsEndedBy(@Param("scheduledStatus") ShiftStatus scheduledStatus,
                                                    @Param("now") LocalDateTime now);

    @Query("""
            select case when count(s) > 0 then true else false end from Shift s
            where s.tenant.id = :tenantId and s.user.id = :userId and s.id <> :shiftId
              and s.status <> com.example.backend_clean_ops.enums.ShiftStatus.CANCELLED and s.removedAt is null
              and s.scheduledStart < :end and s.scheduledEnd > :start
            """)
    boolean existsOverlappingAssignment(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId,
                                       @Param("shiftId") UUID shiftId, @Param("start") LocalDateTime start,
                                       @Param("end") LocalDateTime end);

}
