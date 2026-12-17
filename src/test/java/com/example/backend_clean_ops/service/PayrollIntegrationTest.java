package com.example.backend_clean_ops.service;

import com.example.backend_clean_ops.entity.*;
import com.example.backend_clean_ops.enums.*;
import jakarta.persistence.EntityManager;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.commons.csv.CSVFormat;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import java.io.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.flyway.enabled=false", "spring.docker.compose.enabled=false"})
@Transactional
class PayrollIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired EntityManager em;
    @Autowired JsonMapper json;
    private MockMvc mvc;
    private User manager, cleaner, other;
    private Site site;
    private Shift regular, extra;
    private static final String EXPORTS = "/api/payroll/exports/";
    private static final String TEMPLATES = "/api/payroll/templates";
    private static final String CONFIG = """
        {"employeeIds":[],"siteIds":[],"grouping":"EMPLOYEE","period":"MONTHLY","shiftType":"BOTH",
         "format":"XLSX","columns":[{"field":"TOTAL_WORKED_HOURS","header":"Hours, total"},
          {"field":"EMPLOYEE_FULL_NAME","header":"Worker"},{"field":"ONE_OFF_WORKED_HOURS","header":"Extra"},
          {"field":"RECURRING_WORKED_HOURS","header":"Regular"},{"field":"ESTIMATED_PAY","header":"Estimate"},
          {"field":"PERIOD_START","header":"Start"},{"field":"HOURS_DIFFERENCE","header":"Delta"}]}
        """;

    @BeforeEach void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var company = tenant();
        manager = employee(company, UserRole.MANAGER);
        cleaner = employee(company, UserRole.CLEANER);
        other = employee(tenant(), UserRole.MANAGER);
        site = site(company);
        var schedule = Schedule.builder().tenant(company).site(site).name("Weekly").build();
        em.persist(schedule);
        regular = shift(cleaner, site, "2026-01-31T22:00");
        regular.setSchedule(schedule);
        regular.setManualOverride(true);
        extra = shift(cleaner, site, "2026-01-02T10:00");
        extra.setActualEnd(extra.getActualStart().plusMinutes(90));
        shift(cleaner, site, "2025-12-31T22:00");
        shift(cleaner, site, "2026-02-01T00:00");
        shift(cleaner, site, "2026-01-02T01:00").setRemovedAt(LocalDateTime.now());
        shift(cleaner, site, "2026-01-03T01:00").setStatus(ShiftStatus.CANCELLED);
        shift(employee(other.getTenant(), UserRole.CLEANER), site(other.getTenant()), "2026-01-03T01:00");
        em.flush();
    }

    @Test void previewMatchesEditableExcelAndCsv() throws Exception {
        var request = request();
        var preview = preview(request).andExpect(jsonPath("$.totalRows").value(1))
                .andExpect(jsonPath("$.summary.matchedShifts").value(2))
                .andExpect(jsonPath("$.rows[0][0]").value(5.5)).andExpect(jsonPath("$.rows[0][1]").value("Alex Smith"))
                .andExpect(jsonPath("$.rows[0][2]").value(1.5)).andExpect(jsonPath("$.rows[0][3]").value(4))
                .andExpect(jsonPath("$.rows[0][4]").value(110)).andExpect(jsonPath("$.rows[0][6]").value(-2.5));
        request.put("fingerprint", fingerprint(preview));
        byte[] bytes = send(manager, EXPORTS + "download", request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            var sheet = book.getSheetAt(0);
            assertThat(sheet.getProtect()).isFalse();
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Hours, total");
            var row = sheet.getRow(1);
            assertThat(row.getCell(0).getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(row.getCell(0).getNumericCellValue()).isEqualTo(5.5);
            assertThat(row.getCell(1).getStringCellValue()).isEqualTo("Alex Smith");
            assertThat(row.getCell(5).getLocalDateTimeCellValue().toLocalDate()).isEqualTo(LocalDate.parse("2026-01-01"));
        }
        config(request).put("format", "CSV");
        request.put("fingerprint", fingerprint(preview(request)));
        var csv = send(manager, EXPORTS + "download", request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        try (var parser = CSVFormat.RFC4180.parse(new StringReader(csv))) {
            var rows = parser.getRecords();
            assertThat(rows.getFirst().get(0)).isEqualTo("Hours, total");
            assertThat(rows.getLast().values()).containsExactly("5.50","Alex Smith","1.50","4.00","110.00","2026-01-01","-2.50");
        }
        extra.setActualEnd(extra.getActualStart().plusHours(2));
        send(manager, EXPORTS + "download", request).andExpect(status().isConflict());
    }

    @Test void previewLimitDoesNotTruncateFilesOrHideStaleDataBeyondThePreview() throws Exception {
        for (int i = 0; i < 55; i++) shift(cleaner, site, "2026-01-10T12:00");
        var r = request();
        config(r).put("grouping", "SHIFT").put("period", "RANGE").put("format", "CSV")
                .putArray("columns").addObject().put("field", "TOTAL_WORKED_HOURS").put("header", "Time");
        var result = preview(r).andExpect(jsonPath("$.totalRows").value(57)).andExpect(jsonPath("$.rows.length()").value(50));
        r.put("fingerprint", fingerprint(result));
        String csv = send(manager, EXPORTS + "download", r).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(csv.lines().count()).isEqualTo(58);
        regular.setActualEnd(regular.getActualEnd().plusHours(1));
        send(manager, EXPORTS + "download", r).andExpect(status().isConflict());
    }

    @Test void combinedFiltersGroupByIdsAndIncludeFormerEmployees() throws Exception {
        var second = site(manager.getTenant());
        shift(cleaner, second, "2026-01-03T12:00");
        shift(employee(manager.getTenant(), UserRole.CLEANER), site, "2026-01-04T12:00");
        cleaner.setActive(false);
        mvc.perform(get(EXPORTS + "options").with(user(manager.getId().toString())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.employees.length()").value(2))
                .andExpect(jsonPath("$.sites.length()").value(2));
        var r = request();
        preview(r).andExpect(jsonPath("$.totalRows").value(2));
        config(r).put("grouping", "EMPLOYEE_SITE");
        preview(r).andExpect(jsonPath("$.totalRows").value(3));
        config(r).putArray("employeeIds").add(cleaner.getId().toString());
        preview(r).andExpect(jsonPath("$.totalRows").value(2));
        config(r).putArray("siteIds").add(site.getId().toString());
        preview(r).andExpect(jsonPath("$.rows[0][0]").value(5.5));
        config(r).put("shiftType", "ONE_OFF");
        preview(r).andExpect(jsonPath("$.rows[0][0]").value(1.5));
        config(r).put("shiftType", "RECURRING");
        preview(r).andExpect(jsonPath("$.rows[0][0]").value(4));
        config(r).put("shiftType", "BOTH").put("period", "WEEKLY");
        preview(r).andExpect(jsonPath("$.totalRows").value(2));
        config(r).put("period", "DAILY");
        preview(r).andExpect(jsonPath("$.totalRows").value(2));
        config(r).put("period","RANGE").put("grouping","SITE").putArray("columns")
                .addObject().put("field","SITE_NAME").put("header","Site");
        preview(r).andExpect(jsonPath("$.rows[0][0]").value("Office"));
    }

    @Test void unknownTimesAndPendingFlagsAreNeverZeroOrDoubleCounted() throws Exception {
        extra.setActualEnd(null);
        extra.setStatus(ShiftStatus.IN_PROGRESS);
        for (var status : EmployeeFlagStatus.values()) {
            var flag = new EmployeeFlag();
            flag.setTenantId(manager.getTenant().getId());
            flag.setEmployeeId(cleaner.getId()); flag.setEmployeeName("Alex");
            flag.setType(EmployeeFlagType.ATTENDANCE_EXCEPTION); flag.setStatus(status);
            flag.setMessage("Check"); flag.setConflictKey("test"); flag.setCreatedAt(Instant.now());
            flag.setFirstShiftId(regular.getId()); em.persist(flag);
        }
        var r = request();
        var result = preview(r).andExpect(jsonPath("$.summary.matchedShifts").value(2))
                .andExpect(jsonPath("$.summary.incompleteShifts").value(1)).andExpect(jsonPath("$.summary.pendingReview").value(1))
                .andExpect(jsonPath("$.rows[0][0]").isEmpty()).andExpect(jsonPath("$.rows[0][6]").isEmpty());
        r.put("fingerprint",fingerprint(result));
        send(manager, EXPORTS + "download", r).andExpect(status().isBadRequest());
        send(manager, EXPORTS + "download", r.put("acknowledgeWarnings",true)).andExpect(status().isOk());
    }

    @Test void missingSnapshotsAndFormulaLikeNames() throws Exception {
        extra.setHourlyRateSnapshot(null);
        site.setHourlyRate(BigDecimal.TEN);
        cleaner.setFirstName("=DANGER");
        var r = request();
        var result = preview(r).andExpect(jsonPath("$.rows[0][4]").isEmpty()).andExpect(jsonPath("$.summary.missingRates").value(1));
        r.put("fingerprint",fingerprint(result)).put("acknowledgeWarnings",true);
        var bytes = send(manager, EXPORTS + "download",r).andReturn().getResponse().getContentAsByteArray();
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertThat(book.getSheetAt(0).getRow(1).getCell(1).getCellType()).isEqualTo(CellType.STRING);
        }
        config(r).put("format","CSV");
        preview(r).andExpect(jsonPath("$.rows[0][1]").value("'=DANGER Smith"));
    }

    @Test void tenantRoleCsrfAndValidation() throws Exception {
        var r = request();
        mvc.perform(get(EXPORTS + "options")).andExpect(status().isUnauthorized());
        mvc.perform(post(EXPORTS + "preview").with(user(manager.getId().toString())).contentType("application/json")
                .content(r.toString())).andExpect(status().isForbidden());
        for (String route : new String[]{EXPORTS + "preview", EXPORTS + "download"})
            send(cleaner,route,r).andExpect(status().isForbidden());
        mvc.perform(get(TEMPLATES).with(user(cleaner.getId().toString()))).andExpect(status().isForbidden());
        config(r).putArray("employeeIds").add(other.getId().toString());
        invalid(r);
        r = request();
        config(r).putArray("siteIds").add(site(other.getTenant()).getId().toString());
        invalid(r);
        invalid(request().put("toDate","2027-02-01"));
        invalid(request().put("toDate","2025-01-01"));
        r = request();
        config(r).put("grouping","SITE");
        invalid(r);
        r = request();
        config(r).putArray("columns").addObject().put("field","SITE_ID").put("header","=HACK");
        config(r).put("grouping","SITE");
        invalid(r);
        config(r).putArray("columns");
        invalid(r);
        manager.setActive(false);
        send(manager, EXPORTS + "preview",request()).andExpect(status().isUnauthorized());
    }

    @Test void templatesAreReusableVersionedAndTenantScoped() throws Exception {
        var body = json.createObjectNode().put("name","Monthly");
        body.set("configuration", config(request()));
        send(cleaner,TEMPLATES,body).andExpect(status().isForbidden());
        var created = send(manager,TEMPLATES,body).andExpect(status().isCreated()).andReturn().getResponse();
        String path = TEMPLATES + "/" + json.readTree(created.getContentAsString()).get("id").asString();
        mvc.perform(get(path).with(user(manager.getId().toString()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.configuration.columns[0].header").value("Hours, total"))
                .andExpect(jsonPath("$.configuration.fromDate").doesNotExist());
        mvc.perform(get(path).with(user(other.getId().toString()))).andExpect(status().isNotFound());
        mvc.perform(get(TEMPLATES).with(user(other.getId().toString()))).andExpect(jsonPath("$.length()").value(0));
        body.put("name","Updated").put("version",0);
        for (int expected : new int[]{404, 200, 409}) {
            User actor = expected == 404 ? other : manager;
            mvc.perform(put(path).with(user(actor.getId().toString())).with(csrf()).contentType("application/json")
                    .content(body.toString())).andExpect(status().is(expected));
        }
        mvc.perform(delete(path).with(user(other.getId().toString())).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(delete(path).with(user(manager.getId().toString())).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get(path).with(user(manager.getId().toString()))).andExpect(status().isNotFound());
    }

    private ObjectNode request() {
        var r = json.createObjectNode().put("fromDate","2026-01-01").put("toDate","2026-01-31");
        r.set("configuration", json.readTree(CONFIG));
        return r;
    }
    private ObjectNode config(ObjectNode r) { return (ObjectNode) r.get("configuration"); }
    private String fingerprint(ResultActions a) throws Exception {
        return json.readTree(a.andReturn().getResponse().getContentAsString()).get("fingerprint").asString();
    }
    private ResultActions send(User actor, String path, ObjectNode r) throws Exception {
        return mvc.perform(post(path).with(user(actor.getId().toString())).with(csrf()).contentType("application/json").content(r.toString()));
    }
    private void invalid(ObjectNode r) throws Exception { send(manager, EXPORTS+"preview",r).andExpect(status().isBadRequest()); }
    private ResultActions preview(ObjectNode r) throws Exception { return send(manager, EXPORTS+"preview",r).andExpect(status().isOk()); }
    private Tenant tenant() {
        Tenant t = Tenant.builder().name("Company").contactName("Pat").contactEmail("pat@example.com")
                .addressLine1("High Street").city("London").postcode("SW1A 1AA").build(); em.persist(t); return t;
    }
    private User employee(Tenant t, UserRole role) {
        User u = User.builder().tenant(t).firstName("Alex").lastName("Smith").email(UUID.randomUUID() + "@example.com")
                .passwordHash("unused").role(role).build(); em.persist(u); return u;
    }
    private Site site(Tenant t) {
        Site s = Site.builder().hourlyRate(BigDecimal.TEN).tenant(t).name("Office").addressLine1("High Street").city("London").postcode("SW1A 1AA").build();
        em.persist(s); return s;
    }
    private Shift shift(User u, Site site, String date) {
        var start = LocalDateTime.parse(date);
        var shift = Shift.builder().tenant(u.getTenant()).user(u).site(site).shiftDate(start.toLocalDate())
                .scheduledStart(start).scheduledEnd(start.plusHours(4)).actualStart(start).actualEnd(start.plusHours(4))
                .hourlyRateSnapshot(new BigDecimal("20.00")).status(ShiftStatus.COMPLETED).build();
        em.persist(shift); return shift;
    }
}
