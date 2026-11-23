package com.example.backend_clean_ops.repository;

import com.example.backend_clean_ops.entity.ShiftOffer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface ShiftOfferRepository extends JpaRepository<ShiftOffer, UUID> {
    @Query("""
            select o from ShiftOffer o join fetch o.shift s join fetch s.site join fetch s.user
            left join fetch s.schedule join fetch o.offeredBy
            where o.tenant.id = :tenantId and o.offeredBy.id <> :cleanerId
              and s.status = com.example.backend_clean_ops.enums.ShiftStatus.SCHEDULED
              and s.actualStart is null and s.actualEnd is null and s.removedAt is null
              and s.scheduledStart > :claimDeadline
            order by s.scheduledStart, s.id
            """)
    List<ShiftOffer> findAvailable(@Param("tenantId") UUID tenantId, @Param("cleanerId") UUID cleanerId,
                                   @Param("claimDeadline") LocalDateTime claimDeadline);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select o from ShiftOffer o join fetch o.shift s join fetch s.tenant join fetch s.site join fetch s.user
            left join fetch s.schedule join fetch o.offeredBy
            where s.id = :shiftId and o.tenant.id = :tenantId
            """)
    Optional<ShiftOffer> findForUpdate(@Param("tenantId") UUID tenantId, @Param("shiftId") UUID shiftId);

    @Query("select o from ShiftOffer o join fetch o.offeredBy where o.shift.id in :shiftIds")
    List<ShiftOffer> findByShiftIdIn(@Param("shiftIds") Collection<UUID> shiftIds);
}
