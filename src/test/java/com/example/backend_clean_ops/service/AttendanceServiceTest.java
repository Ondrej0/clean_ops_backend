package com.example.backend_clean_ops.service;

import com.example.backend_clean_ops.dto.request.AttendanceRequest;
import com.example.backend_clean_ops.dto.responses.AttendanceResponse;
import com.example.backend_clean_ops.entity.Shift;
import com.example.backend_clean_ops.entity.Site;
import com.example.backend_clean_ops.entity.Tenant;
import com.example.backend_clean_ops.entity.User;
import com.example.backend_clean_ops.enums.ShiftStatus;
import com.example.backend_clean_ops.repository.ShiftRepository;
import com.example.backend_clean_ops.repository.SiteRepository;
import com.example.backend_clean_ops.repository.TenantRepository;
import com.example.backend_clean_ops.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.web.server.ResponseStatusException;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceServiceTest {

    @Mock
    private ShiftRepository shiftRepository;
    @Mock
    private TenantRepository tenantRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private SiteRepository siteRepository;
    @Mock
    private EmployeeFlagService employeeFlags;

    private AttendanceService attendanceService;

    @BeforeEach
    void setUp() {
        attendanceService = new AttendanceService(
                shiftRepository,
                tenantRepository,
                userRepository,
                siteRepository,
                employeeFlags,
                new ShiftTimingPolicy(),
                Clock.fixed(Instant.parse("2026-07-27T08:30:00Z"), ZoneOffset.UTC)
        );
    }

    @Test
    @DisplayName("Should set actual start and mark shift in progress when clocking in")
    void clockIn_whenRequestMatchesShift_shouldUpdateAndSaveShift() {
        TestData data = matchingTestData();
        when(data.shiftSite().getHourlyRate()).thenReturn(new java.math.BigDecimal("18.50"));

        AttendanceResponse response = attendanceService.clockIn(data.request());

        assertAll(
                () -> assertEquals(data.clockedAt(), data.shift().getActualStart()),
                () -> assertNull(data.shift().getActualEnd()),
                () -> assertEquals(ShiftStatus.IN_PROGRESS, data.shift().getStatus()),
                () -> assertEquals(new java.math.BigDecimal("18.50"), data.shift().getHourlyRateSnapshot()),
                () -> assertEquals(ShiftStatus.IN_PROGRESS, response.shiftStatus())
        );
        verifyLookupsAndSave(data);
        verifyNoInteractions(employeeFlags);
    }

    @Test
    @DisplayName("Should set actual end and mark shift completed when clocking out")
    void clockOut_whenRequestMatchesShift_shouldUpdateAndSaveShift() {
        TestData data = matchingTestData();
        data.shift().setStatus(ShiftStatus.IN_PROGRESS);
        data.shift().setActualStart(data.clockedAt().minusHours(1));

        AttendanceResponse response = attendanceService.clockOut(data.request());

        assertAll(
                () -> assertEquals(data.clockedAt().minusHours(1), data.shift().getActualStart()),
                () -> assertEquals(data.clockedAt(), data.shift().getActualEnd()),
                () -> assertEquals(ShiftStatus.COMPLETED, data.shift().getStatus()),
                () -> assertEquals(ShiftStatus.COMPLETED, response.shiftStatus())
        );
        verifyLookupsAndSave(data);
        verify(employeeFlags).recordAttendanceException(data.shift());
    }

    @Test
    @DisplayName("Should reject clock in when shift cannot be found")
    void clockIn_whenShiftMissing_shouldThrowException() {
        AttendanceRequest request = request();
        when(shiftRepository.findForAttendance(request.shiftId())).thenReturn(Optional.empty());

        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> attendanceService.clockIn(request)
        );

        assertEquals("Shift ID not found.", ((ResponseStatusException) exception).getReason());
        verify(shiftRepository).findForAttendance(request.shiftId());
        verifyNoInteractions(tenantRepository, userRepository, siteRepository);
        verifyNoMoreInteractions(shiftRepository);
    }

    @Test
    @DisplayName("Should reject clock out when user cannot be found")
    void clockOut_whenUserMissing_shouldThrowException() {
        AttendanceRequest request = request();
        Shift shift = mock(Shift.class);
        Tenant tenant = mock(Tenant.class);
        when(shiftRepository.findForAttendance(request.shiftId())).thenReturn(Optional.of(shift));
        when(tenantRepository.findById(request.tenantId())).thenReturn(Optional.of(tenant));
        when(userRepository.findById(request.userId())).thenReturn(Optional.empty());

        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> attendanceService.clockOut(request)
        );

        assertEquals("User ID not found.", ((ResponseStatusException) exception).getReason());
        verify(shiftRepository).findForAttendance(request.shiftId());
        verify(tenantRepository).findById(request.tenantId());
        verify(userRepository).findById(request.userId());
        verifyNoInteractions(siteRepository);
        verify(shiftRepository, never()).save(shift);
        verifyNoMoreInteractions(shiftRepository, tenantRepository, userRepository);
    }

    @Test
    @DisplayName("Should reject clock in when tenant does not match the shift")
    void clockIn_whenTenantDoesNotMatch_shouldThrowException() {
        TestData data = matchingTestData();
        when(data.shiftTenant().getId()).thenReturn(UUID.randomUUID());

        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> attendanceService.clockIn(data.request())
        );

        assertEquals("Tenant does not match", ((ResponseStatusException) exception).getReason());
        verify(shiftRepository, never()).save(data.shift());
    }

    @Test
    @DisplayName("Should reject clock out when user does not match the shift")
    void clockOut_whenUserDoesNotMatch_shouldThrowException() {
        TestData data = matchingTestData();
        when(data.shiftUser().getId()).thenReturn(UUID.randomUUID());

        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> attendanceService.clockOut(data.request())
        );

        assertEquals("User does not match", ((ResponseStatusException) exception).getReason());
        verify(shiftRepository, never()).save(data.shift());
    }

    @Test
    @DisplayName("Should reject clock out when site does not match the shift")
    void clockOut_whenSiteDoesNotMatch_shouldThrowException() {
        TestData data = matchingTestData();
        when(data.shiftSite().getId()).thenReturn(UUID.randomUUID());

        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> attendanceService.clockOut(data.request())
        );

        assertEquals("Site does not match", ((ResponseStatusException) exception).getReason());
        verify(shiftRepository, never()).save(data.shift());
    }

    @Test
    void clockIn_usesServerTime() {
        TestData data = matchingTestData();
        attendanceService.clockIn(data.request());
        assertEquals(data.clockedAt(), data.shift().getActualStart());
    }

    @Test
    void clockIn_rejectsExpiredWindowDespiteBackdatedRequest() {
        TestData data = matchingTestData();
        data.shift().setScheduledStart(data.clockedAt().minusHours(6));
        data.shift().setScheduledEnd(data.clockedAt().minusHours(3));
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> attendanceService.clockIn(data.request()));
        assertEquals(409, error.getStatusCode().value());
        assertNull(data.shift().getActualStart());
        verify(shiftRepository, never()).save(data.shift());
    }

    @Test
    void clockOut_rejectsExpiredDeadlineWithoutInventingFinishTime() {
        TestData data = matchingTestData();
        data.shift().setStatus(ShiftStatus.IN_PROGRESS);
        data.shift().setActualStart(data.clockedAt().minusHours(6));
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> attendanceService.clockOut(data.request()));
        assertEquals(409, error.getStatusCode().value());
        assertNull(data.shift().getActualEnd());
        assertEquals(ShiftStatus.IN_PROGRESS, data.shift().getStatus());
        verify(shiftRepository, never()).save(data.shift());
    }

    @Test
    void clockIn_rejectsDuplicateWithoutOverwritingOriginalStart() {
        TestData data = matchingTestData();
        data.shift().setActualStart(data.clockedAt().minusMinutes(10));
        data.shift().setStatus(ShiftStatus.IN_PROGRESS);
        assertThrows(ResponseStatusException.class, () -> attendanceService.clockIn(data.request()));
        assertEquals(data.clockedAt().minusMinutes(10), data.shift().getActualStart());
        verify(shiftRepository, never()).save(data.shift());
    }

    private TestData matchingTestData() {
        AttendanceRequest request = request();
        LocalDateTime clockedAt = LocalDateTime.of(2026, 7, 27, 9, 30);
        Shift shift = new Shift();
        Tenant requestedTenant = mock(Tenant.class);
        Tenant shiftTenant = mock(Tenant.class);
        User requestedUser = mock(User.class);
        User shiftUser = mock(User.class);
        Site requestedSite = mock(Site.class);
        Site shiftSite = mock(Site.class);

        shift.setScheduledStart(clockedAt);
        shift.setScheduledEnd(clockedAt.plusHours(3));
        shift.setTenant(shiftTenant);
        shift.setUser(shiftUser);
        shift.setSite(shiftSite);

        when(shiftRepository.findForAttendance(request.shiftId())).thenReturn(Optional.of(shift));
        when(tenantRepository.findById(request.tenantId())).thenReturn(Optional.of(requestedTenant));
        when(userRepository.findById(request.userId())).thenReturn(Optional.of(requestedUser));
        when(siteRepository.findById(request.siteId())).thenReturn(Optional.of(requestedSite));
        lenient().when(requestedTenant.getId()).thenReturn(request.tenantId());
        lenient().when(shiftTenant.getId()).thenReturn(request.tenantId());
        lenient().when(requestedUser.getId()).thenReturn(request.userId());
        lenient().when(shiftUser.getId()).thenReturn(request.userId());
        lenient().when(requestedSite.getId()).thenReturn(request.siteId());
        lenient().when(shiftSite.getId()).thenReturn(request.siteId());

        return new TestData(request, shift, shiftTenant, shiftUser, shiftSite, clockedAt);
    }

    private AttendanceRequest request() {
        return new AttendanceRequest(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID()
        );
    }

    private void verifyLookupsAndSave(TestData data) {
        verify(shiftRepository).findForAttendance(data.request().shiftId());
        verify(tenantRepository).findById(data.request().tenantId());
        verify(userRepository).findById(data.request().userId());
        verify(siteRepository).findById(data.request().siteId());
        verify(shiftRepository).save(data.shift());
    }

    private record TestData(
            AttendanceRequest request,
            Shift shift,
            Tenant shiftTenant,
            User shiftUser,
            Site shiftSite,
            LocalDateTime clockedAt
    ) {
    }
}
