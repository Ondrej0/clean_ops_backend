package com.example.backend_clean_ops.repository;

import com.example.backend_clean_ops.dto.request.PayrollExportRequest;
import com.example.backend_clean_ops.dto.responses.PayrollShift;
import com.example.backend_clean_ops.enums.UserRole;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import java.util.*;

@Repository
@RequiredArgsConstructor
public class PayrollReportRepository {
    private final EntityManager em;
    public record Choice(UUID id, String name) {}

    public List<Choice> employees(UUID tenant) {
        return em.createQuery("""
            select u.id, concat(u.firstName, ' ', u.lastName) from User u
            where u.tenant.id = :tenant and (u.role = :cleaner or exists
                (select 1 from Shift s where s.tenant.id = :tenant and s.user = u and s.removedAt is null))
            order by u.lastName, u.firstName, u.id
            """, Choice.class).setParameter("tenant", tenant).setParameter("cleaner", UserRole.CLEANER).getResultList();
    }

    public List<Choice> sites(UUID tenant) {
        return em.createQuery("select s.id, s.name from Site s where s.tenant.id = :tenant order by s.name, s.id",
                Choice.class).setParameter("tenant", tenant).getResultList();
    }

    public boolean validFilters(UUID tenant, List<UUID> employees, List<UUID> sites) {
        return (employees.isEmpty() || em.createQuery("""
                select count(u) from User u where u.tenant.id = :tenant and u.id in :ids
                """, Long.class).setParameter("tenant", tenant).setParameter("ids", employees).getSingleResult() == employees.size())
                && (sites.isEmpty() || em.createQuery("""
                select count(s) from Site s where s.tenant.id = :tenant and s.id in :ids
                """, Long.class).setParameter("tenant", tenant).setParameter("ids", sites).getSingleResult() == sites.size());
    }

    public List<PayrollShift> shifts(UUID tenant, PayrollExportRequest request, int limit) {
        var config = request.configuration();
        String hql = """
            select s.id, u.id, u.firstName, u.lastName, site.id, site.name, sc.id, sc.name,
                   s.manualOverride, s.shiftDate, s.scheduledStart, s.scheduledEnd, s.actualStart, s.actualEnd,
                   s.status, s.hourlyRateSnapshot, exists (
                       select 1 from EmployeeFlag f where f.tenantId = :tenant and f.firstShiftId = s.id
                       and f.type = ATTENDANCE_EXCEPTION and f.status = OPEN)
            from Shift s join s.user u join s.site site left join s.schedule sc
            where s.tenant.id = :tenant and u.tenant.id = :tenant and site.tenant.id = :tenant
            and (sc.id is null or sc.tenant.id = :tenant)
            and s.removedAt is null and s.status <> CANCELLED and s.shiftDate between :start and :end
            """;
        if (!config.employeeIds().isEmpty()) hql += " and u.id in :employees";
        if (!config.siteIds().isEmpty()) hql += " and site.id in :sites";
        hql += switch (config.shiftType()) {
            case BOTH -> "";
            case RECURRING -> " and s.schedule is not null";
            case ONE_OFF -> " and s.schedule is null";
        };
        var query = em.createQuery(hql + " order by s.scheduledStart, s.id", PayrollShift.class)
                .setParameter("tenant", tenant).setParameter("start", request.fromDate()).setParameter("end", request.toDate());
        if (!config.employeeIds().isEmpty()) query.setParameter("employees", config.employeeIds());
        if (!config.siteIds().isEmpty()) query.setParameter("sites", config.siteIds());
        return query.setMaxResults(limit).getResultList();
    }
}
