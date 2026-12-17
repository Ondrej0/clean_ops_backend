package com.example.backend_clean_ops.service;

import com.example.backend_clean_ops.dto.responses.GetShiftsResponse;
import com.example.backend_clean_ops.dto.responses.GetShiftsResponse.ShiftDetails;
import com.example.backend_clean_ops.dto.responses.GetShiftsResponse.SiteDetails;
import com.example.backend_clean_ops.dto.responses.GetShiftsResponse.EmployeeDetails;
import com.example.backend_clean_ops.dto.request.CreateShiftRequest;
import com.example.backend_clean_ops.dto.request.UpdateShiftRequest;
import com.example.backend_clean_ops.dto.request.CorrectShiftRequest;
import com.example.backend_clean_ops.dto.request.ManagerAttendanceRequest;
import com.example.backend_clean_ops.entity.ShiftCorrection;
import com.example.backend_clean_ops.entity.Shift;
import com.example.backend_clean_ops.entity.User;
import com.example.backend_clean_ops.entity.EmployeeFlag;
import com.example.backend_clean_ops.entity.ShiftOffer;
import com.example.backend_clean_ops.enums.ShiftStatus;
import com.example.backend_clean_ops.enums.UserRole;
import com.example.backend_clean_ops.repository.SiteRepository;
import com.example.backend_clean_ops.repository.ShiftRepository;
import com.example.backend_clean_ops.repository.TenantRepository;
import com.example.backend_clean_ops.repository.UserRepository;
import com.example.backend_clean_ops.repository.EmployeeFlagRepository;
import com.example.backend_clean_ops.repository.ShiftCorrectionRepository;
import com.example.backend_clean_ops.repository.ShiftOfferRepository;
import com.example.backend_clean_ops.dto.responses.GetShiftOffersResponse;
import com.example.backend_clean_ops.enums.EmployeeFlagType;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.UUID;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
@RequiredArgsConstructor
public class ShiftService {
    private final ShiftRepository shiftRepository;
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final SiteRepository siteRepository;
    private final ShiftTimingPolicy timing;
    private final Clock clock;
    private final EmployeeFlagRepository employeeFlags;
    private final ShiftCorrectionRepository shiftCorrections;
    private final ShiftOfferRepository shiftOffers;

    @Transactional(readOnly = true)
    public GetShiftsResponse getShifts(UUID tenantId, UUID userId) {
        return getShifts(tenantId, userId, null, null);
    }

    @Transactional(readOnly = true)
    public GetShiftsResponse getShifts(UUID tenantId, UUID userId, LocalDate fromDate, LocalDate toDate) {
        validateRange(fromDate, toDate);
        if (!userRepository.existsByIdAndTenantId(userId, tenantId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found in tenant.");
        }
        var earliest = shiftRepository.earliestShiftDate(tenantId, userId);
        return response(tenantId, fromDate, toDate, (from, until) -> shiftRepository.findInWindow(tenantId, userId, from, until), earliest);
    }

    @Transactional(readOnly = true)
    public GetShiftsResponse getShiftsBySite(UUID tenantId, UUID siteId) {
        return getShiftsBySite(tenantId, siteId, null, null);
    }

    @Transactional(readOnly = true)
    public GetShiftsResponse getShiftsBySite(UUID tenantId, UUID siteId, LocalDate fromDate, LocalDate toDate) {
        validateRange(fromDate, toDate);
        return response(tenantId, fromDate, toDate, (from, until) -> shiftRepository.findBySiteInWindow(tenantId, siteId, from, until), null);
    }

    @Transactional
    public ShiftDetails createShift(UUID tenantId, CreateShiftRequest request) {
        validateTimes(request.scheduledStart(), request.scheduledEnd());
        var tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var site = siteRepository.findById(request.siteId())
                .filter(value -> value.getTenant().getId().equals(tenantId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Site not found in tenant."));
        User cleaner = cleaner(tenantId, request.userId());
        Shift shift = Shift.builder()
                .tenant(tenant).site(site).user(cleaner)
                .shiftDate(request.scheduledStart().toLocalDate())
                .scheduledStart(request.scheduledStart()).scheduledEnd(request.scheduledEnd())
                .status(ShiftStatus.SCHEDULED).manualOverride(true).build();
        return details(shiftRepository.save(shift), clock.instant());
    }

    @Transactional
    public ShiftDetails updateShift(UUID tenantId, UUID shiftId, UpdateShiftRequest request) {
        validateTimes(request.scheduledStart(), request.scheduledEnd());
        Shift shift = reschedulableShift(tenantId, shiftId);
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ShiftTimingPolicy.ZONE);
        boolean reschedulingLate = !shift.getScheduledStart().isAfter(now);
        if (reschedulingLate && (request.reason() == null || request.reason().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give a reason when rescheduling a shift whose start time has passed.");
        }
        User cleaner = cleaner(tenantId, request.userId());
        preserveOrigin(shift);
        shift.setUser(cleaner);
        shift.setShiftDate(request.scheduledStart().toLocalDate());
        shift.setScheduledStart(request.scheduledStart());
        shift.setScheduledEnd(request.scheduledEnd());
        shift.setManualOverride(true);
        if (reschedulingLate) appendManagerNote(shift, "Rescheduled: " + request.reason().trim());
        return details(shiftRepository.save(shift), clock.instant());
    }

    /** Captures the original facts before a manager corrects a historical worker or worked time. */
    @Transactional
    public ShiftDetails correctShift(UUID tenantId, UUID managerId, UUID shiftId, CorrectShiftRequest request) {
        validateTimes(request.actualStart(), request.actualEnd());
        Shift shift = shiftRepository.findForManagerUpdate(shiftId)
                .filter(value -> value.getTenant().getId().equals(tenantId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (shift.getStatus() == ShiftStatus.CANCELLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cancelled shifts cannot be corrected.");
        }
        User cleaner = cleaner(tenantId, request.userId());
        User manager = userRepository.findById(managerId)
                .filter(user -> user.getTenant().getId().equals(tenantId))
                .filter(user -> user.getRole() == UserRole.MANAGER)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        preserveOrigin(shift);
        shiftCorrections.save(ShiftCorrection.builder()
                .shift(shift).tenant(shift.getTenant()).originalUser(shift.getUser())
                .originalActualStart(shift.getActualStart()).originalActualEnd(shift.getActualEnd())
                .correctedUser(cleaner).correctedActualStart(request.actualStart()).correctedActualEnd(request.actualEnd())
                .reason(request.reason().trim()).correctedBy(manager).build());
        shift.setUser(cleaner);
        shift.setActualStart(request.actualStart());
        shift.setActualEnd(request.actualEnd());
        shift.setStatus(ShiftStatus.COMPLETED);
        shift.setManualOverride(true);
        return details(shiftRepository.save(shift), clock.instant());
    }

    @Transactional
    public ShiftDetails managerClockIn(UUID tenantId, UUID managerId, UUID shiftId, ManagerAttendanceRequest request) {
        Shift shift = reschedulableShift(tenantId, shiftId);
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ShiftTimingPolicy.ZONE);
        if (shift.getScheduledStart().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A manager cannot clock in before the scheduled start.");
        }
        shift.setActualStart(now);
        if (shift.getHourlyRateSnapshot() == null) shift.setHourlyRateSnapshot(shift.getSite().getHourlyRate());
        shift.setStatus(ShiftStatus.IN_PROGRESS);
        appendManagerNote(shift, "Manager clock-in by " + managerId + ": " + request.reason().trim());
        return details(shiftRepository.save(shift), clock.instant());
    }

    @Transactional
    public ShiftDetails managerClockOut(UUID tenantId, UUID managerId, UUID shiftId, ManagerAttendanceRequest request) {
        Shift shift = shiftRepository.findForManagerUpdate(shiftId)
                .filter(value -> value.getTenant().getId().equals(tenantId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ShiftTimingPolicy.ZONE);
        if (shift.getStatus() != ShiftStatus.IN_PROGRESS || shift.getActualStart() == null || shift.getActualEnd() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an in-progress shift can be clocked out by a manager.");
        }
        if (!now.isAfter(shift.getActualStart())) now = shift.getActualStart().plusSeconds(1);
        shift.setActualEnd(now);
        shift.setStatus(ShiftStatus.COMPLETED);
        appendManagerNote(shift, "Manager clock-out by " + managerId + ": " + request.reason().trim());
        return details(shiftRepository.save(shift), clock.instant());
    }

    @Transactional
    public void removeShift(UUID tenantId, UUID shiftId) {
        Shift shift = editableShift(tenantId, shiftId);
        preserveOrigin(shift);
        shift.setManualOverride(true);
        shift.setRemovedAt(LocalDateTime.ofInstant(clock.instant(), ShiftTimingPolicy.ZONE));
        shiftRepository.save(shift);
    }

    @Transactional
    public ShiftDetails offerShift(UUID tenantId, UUID cleanerId, UUID shiftId) {
        Shift shift = shiftRepository.findForManagerUpdate(shiftId)
                .filter(value -> value.getTenant().getId().equals(tenantId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!shift.getUser().getId().equals(cleanerId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        requireOfferable(shift, clock.instant());
        if (shiftOffers.findForUpdate(tenantId, shiftId).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This shift is already offered for cover.");
        }
        User cleaner = cleaner(tenantId, cleanerId);
        shiftOffers.save(ShiftOffer.builder().tenant(shift.getTenant()).shift(shift).offeredBy(cleaner)
                .offeredAt(LocalDateTime.ofInstant(clock.instant(), ShiftTimingPolicy.ZONE)).build());
        return details(shift, clock.instant());
    }

    @Transactional
    public ShiftDetails withdrawOffer(UUID tenantId, UUID cleanerId, UUID shiftId) {
        ShiftOffer offer = shiftOffers.findForUpdate(tenantId, shiftId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Shift offer not found."));
        if (!offer.getOfferedBy().getId().equals(cleanerId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        Shift shift = offer.getShift();
        if (shift.getStatus() != ShiftStatus.SCHEDULED || shift.getActualStart() != null || shift.getActualEnd() != null
                || !shift.getScheduledStart().isAfter(LocalDateTime.ofInstant(clock.instant(), ShiftTimingPolicy.ZONE))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an unstarted shift offer can be withdrawn.");
        }
        shiftOffers.delete(offer);
        return details(shift, clock.instant());
    }

    @Transactional(readOnly = true)
    public GetShiftOffersResponse getAvailableOffers(UUID tenantId, UUID cleanerId) {
        cleaner(tenantId, cleanerId);
        Instant now = clock.instant();
        LocalDateTime deadline = LocalDateTime.ofInstant(now.plus(Duration.ofHours(1)), ShiftTimingPolicy.ZONE);
        var offers = shiftOffers.findAvailable(tenantId, cleanerId, deadline).stream()
                .map(offer -> new GetShiftOffersResponse.OfferDetails(details(offer.getShift(), now),
                        timing.timestamp(offer.getOfferedAt()), employee(offer.getOfferedBy())))
                .toList();
        return new GetShiftOffersResponse(ShiftTimingPolicy.ZONE.getId(), offers);
    }

    @Transactional
    public ShiftDetails claimOffer(UUID tenantId, UUID cleanerId, UUID shiftId) {
        ShiftOffer offer = shiftOffers.findForUpdate(tenantId, shiftId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "This shift is no longer available."));
        User claimant = cleaner(tenantId, cleanerId);
        if (offer.getOfferedBy().getId().equals(claimant.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot take your own offered shift.");
        }
        Shift shift = offer.getShift();
        requireOfferable(shift, clock.instant());
        if (shiftRepository.existsOverlappingAssignment(tenantId, claimant.getId(), shift.getId(),
                shift.getScheduledStart(), shift.getScheduledEnd())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This shift overlaps another shift assigned to you.");
        }
        preserveOrigin(shift);
        shift.setUser(claimant);
        shift.setManualOverride(true);
        shiftOffers.delete(offer);
        return details(shiftRepository.save(shift), clock.instant());
    }

    private void requireOfferable(Shift shift, Instant now) {
        LocalDateTime deadline = LocalDateTime.ofInstant(now.plus(Duration.ofHours(1)), ShiftTimingPolicy.ZONE);
        if (shift.getStatus() != ShiftStatus.SCHEDULED || shift.getActualStart() != null || shift.getActualEnd() != null
                || shift.getRemovedAt() != null || !shift.getScheduledStart().isAfter(deadline)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only an unstarted scheduled shift more than one hour away can be offered or claimed.");
        }
    }

    private User cleaner(UUID tenantId, UUID userId) {
        return userRepository.findById(userId)
                .filter(user -> user.getTenant().getId().equals(tenantId))
                .filter(User::isActive)
                .filter(user -> user.getRole() == UserRole.CLEANER)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Active cleaner not found in tenant."));
    }

    private Shift editableShift(UUID tenantId, UUID shiftId) {
        Shift shift = reschedulableShift(tenantId, shiftId);
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ShiftTimingPolicy.ZONE);
        if (!shift.getScheduledStart().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only future shifts can be removed.");
        }
        return shift;
    }

    private Shift reschedulableShift(UUID tenantId, UUID shiftId) {
        Shift shift = shiftRepository.findForManagerUpdate(shiftId)
                .filter(value -> value.getTenant().getId().equals(tenantId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (shift.getStatus() != ShiftStatus.SCHEDULED || shift.getActualStart() != null
                || shift.getActualEnd() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only unstarted scheduled shifts can be rescheduled.");
        }
        return shift;
    }

    private void validateTimes(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null || !end.isAfter(start)
                || Duration.between(start, end).compareTo(Duration.ofHours(24)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Shift end must be after start and no more than 24 hours later.");
        }
    }

    private void preserveOrigin(Shift shift) {
        if (shift.getSchedule() != null && shift.getSourceUserId() == null) {
            shift.setSourceUserId(shift.getUser().getId());
            shift.setSourceScheduledStart(shift.getScheduledStart());
            shift.setSourceScheduledEnd(shift.getScheduledEnd());
        }
    }

    private void appendManagerNote(Shift shift, String note) {
        shift.setManagerNote((shift.getManagerNote() == null || shift.getManagerNote().isBlank())
                ? note : shift.getManagerNote() + "\n" + note);
    }

    private void validateRange(LocalDate fromDate, LocalDate toDate) {
        if ((fromDate == null) != (toDate == null)
                || (fromDate != null && (toDate.isBefore(fromDate)
                || java.time.temporal.ChronoUnit.DAYS.between(fromDate, toDate) > 365
                || toDate.equals(LocalDate.MAX)))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide both dates in order, at most 366 days apart (inclusive).");
        }
    }

    private GetShiftsResponse response(UUID tenantId, LocalDate fromDate, LocalDate toDate, ShiftWindowQuery query, LocalDate earliest) {
        Instant now = clock.instant();
        LocalDate today = now.atZone(ShiftTimingPolicy.ZONE).toLocalDate();
        LocalDate from = fromDate == null ? today.minusDays(3) : fromDate;
        LocalDate to = toDate == null ? today.plusDays(3) : toDate;
        var source = query.find(from.atStartOfDay(), to.plusDays(1).atStartOfDay());
        var exceptionByShift = employeeFlags.findByTenantIdAndTypeAndFirstShiftIdIn(tenantId,
                        EmployeeFlagType.ATTENDANCE_EXCEPTION, source.stream().map(Shift::getId).toList())
                .stream().collect(java.util.stream.Collectors.toMap(EmployeeFlag::getFirstShiftId, flag -> flag,
                        (first, ignored) -> first));
        var offers = source.isEmpty() ? java.util.Map.<UUID, ShiftOffer>of() : shiftOffers.findByShiftIdIn(
                source.stream().map(Shift::getId).toList()).stream()
                .collect(java.util.stream.Collectors.toMap(offer -> offer.getShift().getId(), offer -> offer));
        var shifts = source.stream().map(shift -> details(shift, now, exceptionByShift.get(shift.getId()), offers.get(shift.getId()))).toList();
        return new GetShiftsResponse(ShiftTimingPolicy.ZONE.getId(), from, to, shifts, earliest);
    }

    @FunctionalInterface
    private interface ShiftWindowQuery {
        java.util.List<Shift> find(LocalDateTime from, LocalDateTime until);
    }

    private ShiftDetails details(Shift shift, Instant now) { return details(shift, now, null, null); }

    private ShiftDetails details(Shift shift, Instant now, EmployeeFlag attendanceException) {
        return details(shift, now, attendanceException, null);
    }

    private ShiftDetails details(Shift shift, Instant now, EmployeeFlag attendanceException, ShiftOffer offer) {
        BigDecimal rate = shift.getHourlyRateSnapshot() != null ? shift.getHourlyRateSnapshot() : shift.getSite().getHourlyRate();
        BigDecimal pay = null;
        if (rate != null && shift.getStatus() == ShiftStatus.COMPLETED && shift.getActualStart() != null && shift.getActualEnd() != null) {
            long seconds = Duration.between(shift.getActualStart(), shift.getActualEnd()).getSeconds();
            if (seconds > 0) pay = rate.multiply(BigDecimal.valueOf(seconds)).divide(BigDecimal.valueOf(3600), 2, RoundingMode.HALF_UP);
        }
        String origin = shift.getSchedule() == null ? "ONE_OFF"
                : shift.isManualOverride() ? "ONE_OFF_OVERRIDE" : "SCHEDULED_OCCURRENCE";
        LocalDateTime localNow = LocalDateTime.ofInstant(now, ShiftTimingPolicy.ZONE);
        boolean managerEditable = shift.getStatus() == ShiftStatus.SCHEDULED && shift.getActualStart() == null
                && shift.getActualEnd() == null && shift.getRemovedAt() == null;
        return new ShiftDetails(shift.getId(), new SiteDetails(shift.getSite().getId(), shift.getSite().getName()),
                employee(shift.getUser()),
                shift.getSchedule() == null ? null : shift.getSchedule().getName(),
                timing.timestamp(shift.getScheduledStart()), timing.timestamp(shift.getScheduledEnd()),
                timing.timestamp(shift.getActualStart()), timing.timestamp(shift.getActualEnd()), shift.getStatus(),
                timing.clockInOpensAt(shift), timing.clockInDeadline(shift), timing.clockOutDeadline(shift),
                timing.canClockIn(shift, now), timing.canClockOut(shift, now), timing.requiresManagerCorrection(shift, now),
                origin, managerEditable, attendanceException == null ? null
                        : new GetShiftsResponse.AttendanceException(attendanceException.getStatus().name(), attendanceException.getMessage()),
                offer == null ? null : new GetShiftsResponse.ShiftOfferState(timing.timestamp(offer.getOfferedAt()), employee(offer.getOfferedBy())),
                rate, pay, shift.getHourlyRateSnapshot() == null);
    }

    private EmployeeDetails employee(User user) {
        return new EmployeeDetails(user.getId(), user.getFirstName(), user.getLastName());
    }
}
