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
    public List<EmployeeFlagResponse> list(UUID siteId) {
        Site site = access.site(siteId);
        return flags.findByTenantIdAndSiteIdAndTypeOrderByStatusAscCreatedAtDescIdAsc(
                site.getTenant().getId(), siteId, EmployeeFlagType.SITE_NOTE)
                .stream().map(EmployeeFlagResponse::from).toList();
    }

    public EmployeeFlagResponse create(UUID siteId, String message) {
        return save(current.get(), access.site(siteId), null, message);
    }

    // Cover and one-off shifts allow posting without granting access to the site's history.
    public EmployeeFlagResponse fromShift(UUID shiftId, String message) {
        User author = current.require(UserRole.CLEANER);
        UUID tenantId = author.getTenant().getId();
        Shift shift = shifts.findForAttendance(shiftId)
                .filter(s -> tenantId.equals(s.getTenant().getId()) && author.getId().equals(s.getUser().getId())
                        && tenantId.equals(s.getSite().getTenant().getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (shift.getStatus() != ShiftStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only completed shifts can have notes.");
        }
        return save(author, shift.getSite(), shiftId, message);
    }

    private EmployeeFlagResponse save(User author, Site site, UUID shiftId, String message) {
        EmployeeFlag note = new EmployeeFlag();
        note.setTenantId(author.getTenant().getId());
        note.setEmployeeId(author.getId());
        note.setEmployeeName(author.getFirstName() + " " + author.getLastName());
        note.setType(EmployeeFlagType.SITE_NOTE);
        note.setSiteId(site.getId());
        note.setSiteName(site.getName());
        note.setFirstShiftId(shiftId);
        note.setMessage(message.strip());
        note.setStatus(EmployeeFlagStatus.OPEN);
        note.setCreatedAt(clock.instant());
        // Each submission is independent, including multiple notes on the same shift.
        note.setConflictKey(UUID.randomUUID().toString());
        note.setOpenConflictKey(note.getConflictKey());
        return EmployeeFlagResponse.from(flags.save(note));
    }
}
