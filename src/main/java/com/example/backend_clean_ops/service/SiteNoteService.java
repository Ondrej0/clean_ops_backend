package com.example.backend_clean_ops.service;

import com.example.backend_clean_ops.dto.responses.EmployeeFlagResponse;
import com.example.backend_clean_ops.entity.*;
import com.example.backend_clean_ops.enums.*;
import com.example.backend_clean_ops.repository.EmployeeFlagRepository;
import com.example.backend_clean_ops.repository.ShiftRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class SiteNoteService {
    private final EmployeeFlagRepository flags;
    private final ShiftRepository shifts;
    private final ResourceAccess access;
    private final CurrentEmployee current;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<EmployeeFlagResponse> list(UUID siteId, EmployeeFlagType type) {
        Site site = access.site(siteId);
        return flags.findByTenantIdAndSiteIdAndTypeOrderByStatusAscCreatedAtDescIdAsc(
                site.getTenant().getId(), siteId, type)
                .stream().map(EmployeeFlagResponse::from).toList();
    }

    public EmployeeFlagResponse create(UUID siteId, String message, EmployeeFlagType type) {
        return save(current.get(), access.site(siteId), null, message, type);
    }

    // Cover and one-off shifts allow posting without granting access to the site's history.
    public EmployeeFlagResponse fromShift(UUID shiftId, String message, EmployeeFlagType type) {
        User author = current.require(UserRole.CLEANER);
        UUID tenantId = author.getTenant().getId();
        Shift shift = shifts.findForAttendance(shiftId)
                .filter(s -> tenantId.equals(s.getTenant().getId()) && author.getId().equals(s.getUser().getId())
                        && tenantId.equals(s.getSite().getTenant().getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (shift.getStatus() != ShiftStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only completed shifts can have notes or issues.");
        }
        return save(author, shift.getSite(), shiftId, message, type);
    }

    private EmployeeFlagResponse save(User author, Site site, UUID shiftId, String message, EmployeeFlagType type) {
        EmployeeFlag flag = new EmployeeFlag();
        flag.setTenantId(author.getTenant().getId());
        flag.setEmployeeId(author.getId());
        flag.setEmployeeName(author.getFirstName() + " " + author.getLastName());
        flag.setType(type);
        flag.setSiteId(site.getId());
        flag.setSiteName(site.getName());
        flag.setFirstShiftId(shiftId);
        flag.setMessage(message.strip());
        flag.setStatus(EmployeeFlagStatus.OPEN);
        flag.setCreatedAt(clock.instant());
        // Each submission is independent, including multiple reports on the same shift.
        flag.setConflictKey(UUID.randomUUID().toString());
        flag.setOpenConflictKey(flag.getConflictKey());
        return EmployeeFlagResponse.from(flags.save(flag));
    }
}
